package io.github.muserooms.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MelBandsTest {
    @Test fun givesWhatTheTrainingGives() {
        val kept = JSONObject(File("../tools/wakeword/tests/mel.json").readText())
        val samples = kept.getJSONArray("samples")
        val out = MelBands().of(FloatArray(samples.length()) { samples.getInt(it).toFloat() })
        val frames = kept.getJSONArray("frames")
        assertEquals(MelBands.FRAMES, frames.length())
        for (f in 0 until MelBands.FRAMES) for (b in 0 until MelBands.BANDS) {
            assertEquals("frame $f band $b", frames.getJSONArray(f).getDouble(b), out[f * MelBands.BANDS + b].toDouble(), 0.01)
        }
    }

    @Test fun aSilentRoomIsFinite() { assertTrue(MelBands().of(FloatArray(MelBands.PIECE)).all { it.isFinite() }) }

    @Test fun theLowerRateKeepsTheToneWhateverTheFrames() {
        val tone = ShortArray(24_000) { (10_000 * sin(2 * PI * 1_000 * it / 24_000)).toInt().toShort() }
        val whole = To16k().convert(tone)
        assertEquals(16_000, whole.size)
        for (i in 200 until 15_900) assertEquals(10_000 * sin(2 * PI * 1_000 * (i - 31.0 / 3) / 16_000), whole[i].toDouble(), 60.0)
        val parts = To16k().let { r -> listOf(480, 1, 7, 960, 3_000).fold(0 to listOf<Float>()) { (at, all), n ->
            at + n to all + r.convert(tone.copyOfRange(at, at + n)).toList() }.second }
        for (i in parts.indices) assertTrue(abs(parts[i] - whole[i]) < 0.01)
        // Above what 16 kHz can hold: gone, not folded back.
        val high = ShortArray(24_000) { (10_000 * sin(2 * PI * 10_500 * it / 24_000)).toInt().toShort() }
        assertTrue(To16k().convert(high).drop(100).dropLast(100).all { abs(it) < 150 })
    }
}
