package io.github.muserooms.phone

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class CallSoundTest {
    private fun tone(hz: Int, rate: Int, count: Int, loud: Double) =
        ShortArray(count) { (loud * sin(2 * PI * hz * it / rate)).toInt().toShort() }

    private fun bytes(samples: ShortArray) =
        ByteArray(samples.size * 2) { (samples[it / 2].toInt() shr (if (it % 2 == 0) 0 else 8)).toByte() }

    /** The peak once the filters have settled. */
    private fun ShortArray.peak() = drop(size / 2).maxOf { abs(it.toInt()) }

    @Test
    fun theMicReachesThePhoneAtItsRateAndTwiceAsLoud() {
        val out = MicToPhone().convert(bytes(tone(1_000, 24_000, 24_000, 5_000.0)))
        assertEquals(8_000, out.size)
        assertTrue("${out.peak()}", out.peak() in 9_000..10_200)
    }

    @Test
    fun aLoudVoiceIsRoundedOffNotWrapped() {
        val out = MicToPhone().convert(bytes(tone(1_000, 24_000, 24_000, 32_000.0)))
        assertTrue("${out.peak()}", out.peak() in 27_000..30_000)
    }

    @Test
    fun whatThePhoneCannotCarryIsTakenOut() {
        // 5 kHz would come back as 3 kHz at the phone's rate.
        val out = MicToPhone().convert(bytes(tone(5_000, 24_000, 24_000, 10_000.0)))
        assertTrue("${out.peak()}", out.peak() < 200)
    }

    @Test
    fun theCallerKeepsTheirLoudnessAtTheSpeaker() {
        val out = PhoneToSpeaker().convert(tone(1_000, 8_000, 8_000, 10_000.0))
        assertEquals(48_000, out.size)
        assertTrue("${out.peak()}", out.peak() in 9_500..10_500)
    }

    @Test
    fun theTopOfTheVoiceStaysClearBothWays() {
        for (hz in listOf(300, 2_500, 3_300)) {
            val heard = PhoneToSpeaker().convert(tone(hz, 8_000, 8_000, 10_000.0)).peak()
            assertTrue("caller at $hz Hz: $heard", heard in 9_700..10_300)
            val sent = MicToPhone(gain = 1.0).convert(bytes(tone(hz, 24_000, 24_000, 3_000.0))).peak()
            assertTrue("room at $hz Hz: $sent", sent in 2_850..3_100)
        }
    }

    @Test
    fun blocksOfAnySizeMakeTheSameSound() {
        val sound = bytes(tone(700, 24_000, 4_800, 8_000.0))
        val whole = MicToPhone().convert(sound)
        val parts = MicToPhone()
        val joined = listOf(0..99, 100..961, 962..9_599).flatMap { parts.convert(sound.sliceArray(it)).asList() }
        assertArrayEquals(whole, joined.toShortArray())
    }
}
