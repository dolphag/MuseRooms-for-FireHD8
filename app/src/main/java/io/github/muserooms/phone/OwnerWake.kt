package io.github.muserooms.phone

import io.github.muserooms.muse.rtc.Pcm16To24
import io.github.muserooms.muse.wakeword.WakeSensitivity
import io.github.muserooms.muse.wakeword.WakeWordDetector
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** Listens to both ends of a phone call, in blocks at [CallSound.RATE]. Never waits. */
internal interface CallEar : Closeable {
    /** From the microphone: the owner, and the caller out of the speaker. */
    fun room(samples: ShortArray)
    /** From the phone, before the speaker has it. */
    fun caller(samples: ShortArray)
}

/** Looks for "Hey Muse" in 24 kHz sound. */
internal interface WakeScorer {
    /** True when it is there. */
    fun feed(pcm24k: ShortArray): Boolean
    /** The best score since the last time this was asked, 0 to 1. */
    fun best(): Float
}

/**
 * "Hey Muse" in a phone call, from the owner. The caller comes out of the speaker beside the microphone, so what
 * they say is looked at too, as it comes from the phone: a "Hey Muse" they just said is not the owner's.
 *
 * This only decides when the call is held. That the caller cannot ask Muse for anything comes from the hold: they
 * are not played while Muse listens ([CallVoice.held]).
 */
internal class OwnerWake(private val room: WakeScorer, private val caller: WakeScorer, private val onWake: () -> Unit) {
    private val roomTo24k = To24k()
    private val callerTo24k = To24k()
    private var callerSaidAt = Long.MIN_VALUE / 2

    /** The best scores, for the log. */
    var roomBest = 0f; private set
    var callerBest = 0f; private set

    fun caller(samples: ShortArray, now: Long) {
        val said = caller.feed(callerTo24k.convert(samples))
        val score = caller.best()
        callerBest = maxOf(callerBest, score)
        if (said || score >= MAYBE) callerSaidAt = now
    }

    fun room(samples: ShortArray, now: Long) {
        val said = room.feed(roomTo24k.convert(samples))
        roomBest = maxOf(roomBest, room.best())
        if (said && now - callerSaidAt > ECHO_MS) onWake()
    }

    fun forgetBest() { roomBest = 0f; callerBest = 0f }

    private class To24k {
        private val filter = Pcm16To24()
        fun convert(samples: ShortArray): ShortArray {
            val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            bytes.asShortBuffer().put(samples)
            val out = filter.feed(bytes.array())
            return ShortArray(out.size / 2).also { ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        }
    }

    companion object {
        /** Far below what wakes Muse: the clean sound from the phone scores higher than its echo in the room. */
        const val MAYBE = 0.1f
        /** From the phone through the speaker, the room and the microphone, and to the end of the word. */
        const val ECHO_MS = 3_000L
    }
}

/** [OwnerWake] on a thread of its own: the call's sound must not wait for the detectors. */
internal class OwnerWakeEar(sensitivity: WakeSensitivity, onWake: () -> Unit, private val log: (String) -> Unit) : CallEar {
    private class Block(val samples: ShortArray, val fromRoom: Boolean, val at: Long)

    private class Scorer(private val detector: WakeWordDetector) : WakeScorer {
        override fun feed(pcm24k: ShortArray) = detector.feed(pcm24k).also { if (it) { taken = detector.takePeakScore(); detector.reset() } }
        private var taken = 0f
        override fun best() = maxOf(taken, detector.takePeakScore()).also { taken = 0f }
    }

    private val blocks = LinkedBlockingQueue<Block>(MAX_WAITING)
    @Volatile private var closed = false
    @Volatile private var lost = 0

    init {
        thread(name = "call-wake") {
            try {
                WakeWordDetector(sensitivity).use { room ->
                    WakeWordDetector(sensitivity).use { caller ->
                        listen(OwnerWake(Scorer(room), Scorer(caller)) { if (!closed) onWake() })
                    }
                }
            } catch (e: Exception) {
                log("no Hey Muse in this call: ${e.message}")
            }
        }
    }

    private fun listen(wake: OwnerWake) {
        log("listening for Hey Muse in the call")
        var toldAt = now()
        var loudest = 0.0
        while (!closed) {
            val block = blocks.poll(200, TimeUnit.MILLISECONDS)
            if (block != null && block.fromRoom) { loudest = maxOf(loudest, rms(block.samples)); wake.room(block.samples, block.at) }
            else if (block != null) wake.caller(block.samples, block.at)
            if (now() - toldAt < TELL_MS) continue
            // Scores and loudness only: why a "Hey Muse" was not taken, without a word of the call.
            log("call wake: room %.2f, caller %.2f, room rms up to %.0f, %d lost, %d waiting"
                .format(Locale.ROOT, wake.roomBest, wake.callerBest, loudest, lost, blocks.size))
            wake.forgetBest()
            loudest = 0.0
            toldAt = now()
        }
    }

    override fun room(samples: ShortArray) = add(samples, true)
    override fun caller(samples: ShortArray) = add(samples, false)
    override fun close() { closed = true }

    private fun add(samples: ShortArray, fromRoom: Boolean) {
        if (!blocks.offer(Block(samples, fromRoom, now()))) lost++
    }

    private fun now() = System.nanoTime() / 1_000_000
    private fun rms(s: ShortArray) = if (s.isEmpty()) 0.0 else sqrt(s.sumOf { it.toDouble() * it } / s.size)

    private companion object {
        /** About three seconds of both, while the detectors load. */
        const val MAX_WAITING = 350
        const val TELL_MS = 5_000L
    }
}
