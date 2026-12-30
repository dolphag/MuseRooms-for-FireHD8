package io.github.muserooms.voice

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

/**
 * A wake word learned from its owner's voice, as muserooms/wakeword writes it: a magic line, a JSON header, then numbers.
 * It comes from outside, so everything is checked, and there is nothing in it to run.
 */
internal class WakeModel private constructor(
    /** As it is shown: ねえミューズ. */
    val phrase: String,
    private val thresholds: Map<Level, Float>,
    /** So many scores in a row must be high enough. */
    val inARow: Int,
    private val mean: FloatArray,
    private val scale: FloatArray,
    private val w1: FloatArray,
    private val b1: FloatArray,
    private val w2: FloatArray,
    private val b2: Float,
) {
    enum class Level { LOW, DEFAULT, HIGH }

    fun threshold(level: Level) = thresholds.getValue(level)

    /** How sure it is that the owner just said the word, 0 to 1. [features]: [STEPS] rows of [SIZE], the oldest first. */
    fun score(features: FloatArray): Float {
        require(features.size == INPUTS)
        val hidden = b1.copyOf()
        for (i in features.indices) {
            val x = (features[i] - mean[i]) * scale[i]
            val row = i * hidden.size
            for (h in hidden.indices) hidden[h] += x * w1[row + h]
        }
        var sum = b2
        for (h in hidden.indices) if (hidden[h] > 0) sum += hidden[h] * w2[h]
        return 1f / (1f + exp(-sum.coerceIn(-30f, 30f)))
    }

    companion object {
        const val STEPS = 16
        const val SIZE = 96
        private const val INPUTS = STEPS * SIZE
        private const val VERSION = 1
        private const val MOST_BYTES = 2_000_000
        private const val MOST_HEADER = 16_384
        private val MAGIC = "MRWAKE1\n".toByteArray(Charsets.US_ASCII)

        /** Throws [IllegalArgumentException] with the reason when the file is not a wake word this app can use. */
        fun parse(bytes: ByteArray): WakeModel {
            require(bytes.size in MAGIC.size + 5..MOST_BYTES) { "wrong size" }
            require(bytes.copyOf(MAGIC.size).contentEquals(MAGIC)) { "not a wake word" }
            val data = ByteBuffer.wrap(bytes, MAGIC.size, bytes.size - MAGIC.size).order(ByteOrder.LITTLE_ENDIAN)
            val size = data.int
            require(size in 2..MOST_HEADER && size <= data.remaining()) { "a damaged header" }
            val text = ByteArray(size).also { data.get(it) }.toString(Charsets.UTF_8)
            val header = runCatching { JSONObject(text) }.getOrElse { throw IllegalArgumentException("a damaged header") }
            return try { read(header, data) } catch (e: org.json.JSONException) { throw IllegalArgumentException("an incomplete header") }
        }

        private fun read(header: JSONObject, data: ByteBuffer): WakeModel {
            require(header.getInt("version") == VERSION) { "made for another version of the app" }
            require(header.getInt("steps") == STEPS && header.getInt("size") == SIZE) { "a different shape" }
            val phrase = header.getString("phrase").trim()
            require(phrase.length in 1..30 && phrase.none { it.isISOControl() }) { "an unusable phrase" }
            val hidden = header.getInt("hidden")
            val inARow = header.getInt("in_a_row")
            require(hidden in 1..256 && inARow in 1..10) { "a different shape" }
            val levels = header.getJSONObject("thresholds")
            val thresholds = Level.entries.associateWith { levels.getDouble(it.name.lowercase()).toFloat() }
            require(thresholds.values.all { it in 0.3f..1f }) { "a threshold out of range" }

            val expected = listOf("mean" to INPUTS, "scale" to INPUTS, "w1" to INPUTS * hidden, "b1" to hidden, "w2" to hidden, "b2" to 1)
            val named = header.getJSONArray("blocks")
            require(named.length() == expected.size && expected.withIndex().all { (i, e) ->
                named.getJSONArray(i).let { it.getString(0) == e.first && it.getInt(1) == e.second }
            }) { "a different shape" }
            require(data.remaining() == expected.sumOf { it.second } * 4) { "a wrong length" }
            val blocks = expected.map { (_, count) -> FloatArray(count) { data.float } }
            require(blocks.all { b -> b.all { it.isFinite() } }) { "damaged numbers" }
            return WakeModel(phrase, thresholds, inARow, blocks[0], blocks[1], blocks[2], blocks[3], blocks[4], blocks[5][0])
        }
    }
}
