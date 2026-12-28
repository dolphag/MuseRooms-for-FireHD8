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

    private inner class Mic : CallMic {
        val room = LinkedBlockingQueue<ShortArray>()
        override fun read() = room.poll(5, TimeUnit.SECONDS)?.takeIf { it.isNotEmpty() }
        override fun close() { events += "mic closed" }
    }

    private val pipe = Pipe()
    private val mic = Mic()
    private val speaker = Speaker()
    private val voice = CallVoice({ events += "pipe"; pipe }, { events += "speaker"; speaker }, { events += "mic"; mic })
    private val block = ShortArray(320)

    private fun soon(what: String, check: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!check()) { assertTrue(what, System.nanoTime() < end); Thread.sleep(5) }
    }

    @Test
    fun theMicIsOpenOnlyInACall() {
        assertEquals(0, events.size)
        voice.start()
        voice.stop()
        mic.room += block  // heard as the call ended: goes nowhere
        soon("the microphone closes") { "mic closed" in events }
        assertEquals(0, pipe.sent.size)
    }

    @Test
    fun bothWaysCarryTheCall() {
        voice.start()
        soon("the microphone opens") { "mic" in events }
        assertEquals(listOf("pipe", "speaker", "mic"), events.take(3))
        mic.room += block
        soon("the room is sent") { pipe.sent.isNotEmpty() }
        assertEquals(320, pipe.sent.single().size)
        pipe.caller += ShortArray(256)
        assertEquals(256, speaker.played.poll(5, TimeUnit.SECONDS)?.size)
        voice.stop()
        soon("the speaker closes") { "speaker closed" in events }
        assertFalse(voice.running)
    }

    @Test
    fun mutedSendsNothingAndEndsWithTheCall() {
        voice.start()
        voice.muted = true
        mic.room += block
        soon("the block is read") { mic.room.isEmpty() }
        voice.stop()
        assertEquals(0, pipe.sent.size)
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
        val broken = CallVoice({ pipe }, { throw IOException("busy") }, { mic })
        broken.start()
        assertFalse(broken.running)
        assertEquals(listOf("pipe closed"), events.toList())
        CallVoice({ throw IOException("none") }, { speaker }, { mic }).also { it.start(); assertFalse(it.running) }
    }

    @Test
    fun theCallSoundEndsWhenTheMicStops() {
        val lost = CopyOnWriteArrayList<Boolean>()
        val call = CallVoice({ pipe }, { speaker }, { mic }, { lost += true })
        call.start()
        mic.room += ShortArray(0)
        soon("tells it") { lost.isNotEmpty() }
        assertFalse(call.running)
        soon("everything closes") { events.containsAll(listOf("mic closed", "pipe closed", "speaker closed")) }
        assertEquals(1, lost.size)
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
