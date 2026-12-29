package io.github.muserooms.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class VoiceLiftTest {
    /** 20 ms of a tone with this level (RMS, dB of full scale). */
    private fun tone(db: Float, frame: Int): ByteArray {
        val top = 10.0.pow(db / 20.0) * 32768 * sqrt(2.0)
        val out = ByteBuffer.allocate(960).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 480) out.putShort((top * sin(2 * PI * 200 * (frame * 480 + i) / 24000)).toInt().toShort())
        return out.array()
    }
    private fun samples(pcm: ByteArray) = ShortArray(pcm.size / 2).also { ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    private fun level(pcm: ByteArray) = samples(pcm).let { s -> 10 * log10(s.sumOf { it.toDouble() * it } / s.size / 32768 / 32768) }

    @Test fun quietSpeechGoesUpToTheTarget() {
        val lift = VoiceLift()
        var last = ByteArray(0)
        for (f in 0 until 500) last = lift.feed(tone(-24f, f), 0f)
        assertEquals(10f, lift.liftDb, 0.2f)
        assertEquals(-14.0, level(last), 0.3)
    }

    @Test fun loudSpeechIsLeftAloneAndLiftHasAnEnd() {
        val loud = VoiceLift(0f)
        for (f in 0 until 300) loud.feed(tone(-10f, f), 0f)
        assertEquals(0f, loud.liftDb, 0.01f)
        val faint = VoiceLift()
        for (f in 0 until 1000) faint.feed(tone(-40f, f), 0f)
        assertEquals(VoiceLift.MOST_DB, faint.liftDb, 0.01f)
    }

    @Test fun pausesDoNotTurnItUp() {
        val lift = VoiceLift()
        for (f in 0 until 500) lift.feed(tone(-20f, f), 0f)
        val before = lift.liftDb
        for (f in 0 until 500) lift.feed(ByteArray(960), 0f)
        for (f in 0 until 500) lift.feed(tone(-42f, f), 0f)
        assertEquals(before, lift.liftDb, 0.01f)
    }

    @Test fun changesSlowly() {
        val lift = VoiceLift(0f)
        for (f in 0 until 50) lift.feed(tone(-30f, f), 0f)
        assertTrue(lift.liftDb <= 3.1f)
    }

    @Test fun trimIsAppliedAndPeaksStayUnderTheTop() {
        val lift = VoiceLift(0f)
        assertEquals(-24.0, level(lift.feed(tone(-14f, 0), -10f)), 0.2)
        val hot = VoiceLift(14f)
        var steepest = 0
        for (f in 0 until 200) {
            // Loud words after quiet ones: the peak comes at once.
            val s = samples(hot.feed(tone(if (f % 40 < 20) -30f else -6f, f), 0f))
            assertTrue(s.all { abs(it.toInt()) < 32767 })
            steepest = maxOf(steepest, s.toList().zipWithNext().maxOf { (a, b) -> abs(a - b) })
        }
        assertTrue("no clicks: $steepest", steepest < 6000)
        assertTrue(hot.heldShare > 0f)
    }

    @Test fun nothingInNothingOut() {
        assertEquals(0, VoiceLift().feed(ByteArray(0), 0f).size)
    }

    @Test fun aCallersVoiceInItsOwnRateAndSmallBlocks() {
        val lift = VoiceLift(startDb = 6f, mostDb = 10f, rate = 16_000)
        val top = 10.0.pow(-22 / 20.0) * 32768 * sqrt(2.0)
        var last = ShortArray(0)
        for (b in 0 until 800) last = lift.feed(ShortArray(120) { (top * sin(2 * PI * 200 * (b * 120 + it) / 16000)).toInt().toShort() }, -5f)
        assertEquals(8f, lift.liftDb, 0.5f)
        assertEquals(120, last.size)
    }
}
