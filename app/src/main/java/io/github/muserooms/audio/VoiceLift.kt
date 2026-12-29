package io.github.muserooms.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Makes a voice, Muse's or a caller's, as loud as songs are: they are made much louder than speech, so at the same volume the voice
 * sounded small. Measures the speech as it plays and turns it up slowly, one lift for the whole voice, so that
 * quiet and loud words stay so. What would be cut off at the top is held down. For 16-bit mono sound; pure.
 */
internal class VoiceLift(startDb: Float = START_DB, private val mostDb: Float = MOST_DB, private val rate: Int = MUSE_RATE) {
    /** What the voice is turned up by now. */
    @Volatile var liftDb = startDb.coerceIn(0f, mostDb)
        private set
    /** The speech's own level as measured, in dB of full scale; null before any speech. */
    @Volatile var speechDb: Float? = null
        private set
    /** How long the peaks were held down, of all the speech, 0 to 1: for the log. */
    val heldShare: Float get() = if (spoken == 0) 0f else held.toFloat() / spoken

    private var power = 0.0
    private var spoken = 0
    private var held = 0
    /** Samples of speech so far. */
    private var heard = 0L
    private var gain = -1f

    /** [pcm] turned up, and by [trimDb] more or less for the volume step it plays at. */
    fun feed(pcm: ByteArray, trimDb: Float): ByteArray {
        val samples = ShortArray(pcm.size / 2)
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        val out = ByteArray(samples.size * 2)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(feed(samples, trimDb))
        return out
    }

    fun feed(input: ShortArray, trimDb: Float): ShortArray {
        val n = input.size
        if (n == 0) return input
        var sum = 0.0
        var peak = 0
        for (i in 0 until n) { val s = input[i].toInt(); sum += s.toDouble() * s; peak = maxOf(peak, abs(s)) }
        val speech = learn(sum / n / FULL / FULL, n)

        val asked = 10f.pow((liftDb + trimDb) / 20f)
        val fits = if (peak == 0) asked else (CEILING / peak).toFloat()
        val target = minOf(asked, fits)
        if (speech) { spoken++; if (fits < asked) held++ }
        // Down at once for a peak, up again slowly.
        val from = if (gain < 0f) target else gain
        val to = if (target < from) target else minOf(target, from * 10f.pow(RISE_DB_PER_S * n / rate / 20f))
        gain = to

        val ramp = minOf(n, rate / RAMPS_PER_S)
        return ShortArray(n) { i ->
            val g = if (i < ramp) from + (to - from) * i / ramp else to
            rounded(input[i] * g.toDouble())
        }
    }

    /** True when the frame is speech and not a pause in it. */
    private fun learn(framePower: Double, samples: Int): Boolean {
        val db = db(framePower)
        if (db < SILENCE_DB || speechDb?.let { db < it - PAUSE_DB } == true) return false
        val part = samples.toDouble() / rate / MEMORY_S
        // The first second counts more: the level is not known yet.
        val weight = maxOf(part, 1.0 / (spoken + 1)).coerceAtMost(1.0)
        power += (framePower - power) * weight
        val level = db(power)
        speechDb = level
        heard += samples
        if (heard < rate * SURE_AFTER_S) return true
        val step = SLOW_DB_PER_S * samples / rate
        liftDb += (TARGET_DB - level).coerceIn(0f, mostDb).minus(liftDb).coerceIn(-step, step)
        return true
    }

    private fun db(power: Double): Float = if (power <= 0.0) -120f else (10 * log10(power)).toFloat()

    /** The top is bent, not cut: only the start of a sudden peak gets there. */
    private fun rounded(v: Double): Short {
        val a = abs(v)
        if (a <= CEILING) return v.toInt().toShort()
        val bent = CEILING + (FULL - 1 - CEILING) * tanh((a - CEILING) / (FULL - 1 - CEILING))
        return (if (v < 0) -bent else bent).toInt().toShort()
    }

    companion object {
        /** Speech as loud as this over its words is about as loud as a song. */
        const val TARGET_DB = -14f
        const val MOST_DB = 14f
        /** What Muse's voice needed when measured, so that the first words are loud enough too. */
        const val START_DB = 10f
        private const val SILENCE_DB = -45f
        private const val PAUSE_DB = 14f
        private const val MUSE_RATE = 24_000
        private const val MEMORY_S = 5.0
        private const val SURE_AFTER_S = 0.5f
        private const val SLOW_DB_PER_S = 3f
        private const val FULL = 32_768.0
        private const val CEILING = FULL * 0.89
        /** 2 ms each. */
        private const val RAMPS_PER_S = 500
        private const val RISE_DB_PER_S = 21f
    }
}
