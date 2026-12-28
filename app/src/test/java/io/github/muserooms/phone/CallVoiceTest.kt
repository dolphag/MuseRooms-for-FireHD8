package io.github.muserooms.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class CallVoiceTest {
    private val events = CopyOnWriteArrayList<String>()

    private inner class Pipe : CallPipe {
        val caller = LinkedBlockingQueue<ShortArray>()
        val sent = CopyOnWriteArrayList<ShortArray>()
        override fun read() = caller.poll(5, TimeUnit.SECONDS)?.takeIf { it.isNotEmpty() }
        override fun write(samples: ShortArray) { sent += samples }
        override fun close() { events += "pipe closed"; caller += ShortArray(0) }
    }

    private inner class Speaker : CallSpeaker {
        val played = LinkedBlockingQueue<ShortArray>()
        override fun play(samples: ShortArray) { played += samples }
        override fun close() { events += "speaker closed" }
    }

    private val pipe = Pipe()
    private val speaker = Speaker()
    private val voice = CallVoice({ events += "pipe"; pipe }, { events += "speaker"; speaker })
    private val mic = ByteArray(960)

    private fun soon(what: String, check: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!check()) { assertTrue(what, System.nanoTime() < end); Thread.sleep(5) }
    }

    @Test
    fun theRoomIsNotHeardOutsideACall() {
        voice.hear(mic)
        voice.start()
        voice.stop()
        voice.hear(mic)
        assertEquals(0, pipe.sent.size)
    }

    @Test
    fun bothWaysCarryTheCall() {
        voice.start()
        assertEquals(listOf("pipe", "speaker"), events.take(2))
        voice.hear(mic)
        assertEquals(160, pipe.sent.single().size)
        pipe.caller += ShortArray(128)
        assertEquals(128, speaker.played.poll(5, TimeUnit.SECONDS)?.size)
        voice.stop()
        soon("the speaker closes") { "speaker closed" in events }
        assertFalse(voice.running)
    }

    @Test
    fun mutedSendsNothingAndEndsWithTheCall() {
        voice.start()
        voice.muted = true
        voice.hear(mic)
        assertEquals(0, pipe.sent.size)
        voice.stop()
        voice.start()
        assertFalse(voice.muted)
        voice.stop()
    }

    @Test
    fun theCallSoundEndsWhenTheServiceGoesAway() {
        voice.start()
        pipe.caller += ShortArray(0)
        soon("stops by itself") { !voice.running }
        assertTrue("pipe closed" in events)
    }

    @Test
    fun withoutASpeakerThePipeIsLetGo() {
        val broken = CallVoice({ pipe }, { throw IOException("busy") })
        broken.start()
        assertFalse(broken.running)
        assertEquals(listOf("pipe closed"), events.toList())
        CallVoice({ throw IOException("none") }, { speaker }).also { it.start(); assertFalse(it.running) }
    }
}

class EchoPhoneTest {
    @Test
    fun theyTalkHereOnlyAfterTheAnswerAndWithTheSoundHere() {
        assertFalse(EchoPhone.talksHere(HandsFreeState(ringing = true, soundHere = true)))
        assertFalse(EchoPhone.talksHere(HandsFreeState(active = true)))
        assertTrue(EchoPhone.talksHere(HandsFreeState(active = true, soundHere = true)))
        // A second call rings while the first goes on.
        assertTrue(EchoPhone.talksHere(HandsFreeState(ringing = true, active = true, soundHere = true)))
    }
}
