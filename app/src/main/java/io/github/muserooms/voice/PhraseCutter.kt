package io.github.muserooms.voice

import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.sqrt

/** Cuts single spoken phrases out of 24 kHz 16-bit sound, given in frames of 20 ms or less. For one thread. */
internal class PhraseCutter {
    enum class Fault { SHORT, LONG, TOO_LOUD }

    sealed interface Heard {
        /** The phrase with a little of the room before and after it. */
        class Phrase(val pcm: ByteArray) : Heard
        class Unusable(val fault: Fault) : Heard
    }

    private val before = ArrayDeque<ByteArray>()
    private var beforeMs = 0.0
    private val said = ByteArrayOutputStream()
    private var room = 0.0
    private var loudMs = 0.0
    private var quietMs = 0.0
    private var spokenMs = 0.0
    private var clipped = 0
    private var speaking = false

    /** The phrase that ended with this frame, or null. */
    fun hear(pcm: ByteArray): Heard? {
        val ms = pcm.size / 2 / SAMPLES_PER_MS
        if (ms == 0.0) return null
        val loudness = loudness(pcm)
        if (room == 0.0) room = loudness.coerceIn(QUIETEST_ROOM, LOUDEST_ROOM)
        if (!speaking) {
            keep(pcm, ms)
            if (loudness > room * STARTS) loudMs += ms
            else { loudMs = 0.0; room = (room + (loudness - room) * 0.05).coerceIn(QUIETEST_ROOM, LOUDEST_ROOM) }
            if (loudMs >= START_MS) begin()
            return null
        }
        said.write(pcm)
        spokenMs += ms
        clipped += clippedIn(pcm)
        quietMs = if (loudness < room * ENDS) quietMs + ms else 0.0
        return when {
            quietMs >= END_MS -> end(if (spokenMs - quietMs < SHORTEST_MS) Fault.SHORT else null)
            spokenMs - quietMs > LONGEST_MS -> end(Fault.LONG)
            else -> null
        }
    }

    private fun keep(pcm: ByteArray, ms: Double) {
        before.addLast(pcm)
        beforeMs += ms
        while (beforeMs > BEFORE_MS) beforeMs -= before.removeFirst().size / 2 / SAMPLES_PER_MS
    }

    private fun begin() {
        speaking = true
        spokenMs = loudMs
        quietMs = 0.0
        clipped = before.sumOf { clippedIn(it) }
        before.forEach { said.write(it) }
    }

    private fun end(fault: Fault?): Heard {
        val pcm = said.toByteArray()
        val wrong = fault ?: if (clipped > pcm.size / 2 * CLIPPED_SHARE) Fault.TOO_LOUD else null
        said.reset(); before.clear(); beforeMs = 0.0; loudMs = 0.0; speaking = false
        // What went on for too long is the room, not a phrase: music, or a fan that was turned on.
        if (fault == Fault.LONG) room = loudness(pcm).coerceIn(QUIETEST_ROOM, LOUDEST_ROOM)
        return if (wrong == null) Heard.Phrase(pcm) else Heard.Unusable(wrong)
    }

    private fun loudness(pcm: ByteArray): Double {
        var sum = 0.0
        each(pcm) { sum += it.toDouble() * it }
        return sqrt(sum / (pcm.size / 2))
    }

    private fun clippedIn(pcm: ByteArray): Int { var n = 0; each(pcm) { if (abs(it) >= 32_600) n++ }; return n }

    private inline fun each(pcm: ByteArray, use: (Int) -> Unit) {
        for (i in 0 until pcm.size / 2) use((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF))
    }

    companion object {
        private const val SAMPLES_PER_MS = 24.0
        /** Loudness (RMS) a quiet and a loud room are taken to have at least and at most. */
        private const val QUIETEST_ROOM = 40.0
        private const val LOUDEST_ROOM = 1_500.0
        private const val STARTS = 3.0
        private const val ENDS = 1.8
        private const val START_MS = 60.0
        /** Longer than the silence inside a phrase. */
        private const val END_MS = 450.0
        private const val BEFORE_MS = 400.0
        private const val SHORTEST_MS = 350.0
        private const val LONGEST_MS = 2_500.0
        private const val CLIPPED_SHARE = 0.005
    }
}
