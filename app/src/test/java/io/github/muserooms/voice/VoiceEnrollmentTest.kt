package io.github.muserooms.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceEnrollmentTest {
    private var now = 0L
    private val saved = mutableListOf<String>()
    private val cues = mutableListOf<VoiceEnrollment.Cue>()
    private val enrollment = VoiceEnrollment({ now }, { cues += it }) { person, _ -> saved += person }

    private fun say(vararg parts: List<ByteArray>) = parts.toList().flatten().forEach { now += 20; enrollment.hear(it) }
    private fun phrase() = say(tone(1_000, 80), tone(800, 4_000), tone(1_000, 80))

    @Test fun countsUpToTheEndAndThenStops() {
        assertTrue(enrollment.begin("owner", listOf("ねえミューズ"), 3))
        assertFalse("one at a time", enrollment.begin("other", listOf("ねえミューズ"), 3))
        phrase()
        assertEquals(1, enrollment.session.value!!.done)
        assertEquals(VoiceEnrollment.Hint.HEARD, enrollment.session.value!!.hint)
        phrase(); phrase(); phrase()
        assertEquals(List(3) { "owner" }, saved)
        assertTrue(enrollment.session.value!!.finished)
        assertFalse(enrollment.active)
        assertEquals(listOf(VoiceEnrollment.Cue.BEGIN, VoiceEnrollment.Cue.TAKEN, VoiceEnrollment.Cue.TAKEN, VoiceEnrollment.Cue.DONE), cues)
    }

    @Test fun theSecondHalfIsFromAcrossTheRoom() {
        val places = (0 until 4).map { VoiceEnrollment.Session("owner", listOf("x"), 4, it).place }
        assertEquals(listOf(VoiceEnrollment.Place.NEAR, VoiceEnrollment.Place.NEAR, VoiceEnrollment.Place.ACROSS, VoiceEnrollment.Place.ACROSS), places)
    }

    @Test fun severalPhrasesComeInTurn() {
        val shown = (0..4).map { VoiceEnrollment.Session("talk", listOf("a", "b", "c"), 4, it).phrase }
        assertEquals(listOf("a", "b", "c", "a", "a"), shown)
        assertFalse(enrollment.begin("talk", listOf("a", " "), 4))
    }

    @Test fun theSoundOfTheDeviceIsNotTaken() {
        enrollment.begin("owner", listOf("x"), 3)
        say(tone(560, 6_000), tone(1_500, 80))
        assertTrue(saved.isEmpty())
        phrase()
        assertEquals(1, saved.size)
    }

    @Test fun nothingIsKeptOutsideASession() {
        phrase()
        enrollment.begin("owner", listOf("x"), 3)
        enrollment.end()
        phrase()
        assertTrue(saved.isEmpty())
    }

    @Test fun givesTheMicrophoneBackWhenNobodySpeaks() {
        enrollment.begin("owner", listOf("x"), 3)
        say(tone(95_000, 80))
        assertNull(enrollment.session.value)
    }
}
