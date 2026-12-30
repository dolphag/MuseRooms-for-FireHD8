package io.github.muserooms.voice

import kotlin.math.sqrt

/**
 * The first moment after the wake word: whether the owner goes on speaking ("Hey Muse, play music") or waits for Muse.
 * It holds the sound back until that is clear, which is before the conversation is connected, so nothing is late.
 *
 * [before] is what was heard up to the wake word, the newest last. Frames are 16-bit PCM of [frameMs] each.
 */
internal class WakeOpening(before: List<ByteArray>, frameMs: Int) {
    sealed interface Answer {
        /** Not clear yet. */
        data object Wait : Answer
        /** The owner goes on: these frames open the conversation, from the first word after the pause if there was one. */
        class Speaking(val frames: List<ByteArray>) : Answer
        /** Nothing follows. The place for the start sound. */
        data object Silent : Answer
    }

    private val held = ArrayList(before)
    private val quietBelow: Double
    private val pause = PAUSE_MS / frameMs
    private val speech = SPEECH_MS / frameMs
    private val noPause = NO_PAUSE_MS / frameMs
    private val silent = SILENT_MS / frameMs
    private var since = 0
    private var quiet = 0
    private var loud = 0
    private var paused = false

    init {
        val levels = before.map(::level)
        val word = levels.maxOrNull() ?: 0.0
        val room = levels.minOrNull() ?: 0.0
        // In a loud room no pause can be told: then all is taken for speech, and nothing is lost.
        quietBelow = maxOf(word * 0.12, room * 2).coerceAtMost(word * 0.5)
        // The word is taken a little after its end, so a pause may have begun already.
        levels.takeLast(LATE_MS / frameMs).forEach(::judge)
    }

    fun hear(frame: ByteArray): Answer {
        held += frame
        since++
        judge(level(frame))
        return when {
            paused && loud >= speech -> Answer.Speaking(held.takeLast(loud + LEAD_FRAMES))
            !paused && since >= noPause -> Answer.Speaking(held)
            // Never in the middle of a sound that may be a word.
            paused && since >= silent && loud == 0 -> Answer.Silent
            else -> Answer.Wait
        }
    }

    private fun judge(level: Double) {
        if (level < quietBelow) { quiet++; loud = 0 } else { loud++; quiet = 0 }
        if (quiet >= pause) paused = true
    }

    companion object {
        /** How much sound up to the wake word is kept: the word and a little more. */
        const val BEFORE_MS = 1_280
        /** Longer than any gap inside the words. */
        private const val PAUSE_MS = 120
        private const val SPEECH_MS = 80
        private const val NO_PAUSE_MS = 400
        /** Who has not gone on by now waits for Muse. */
        private const val SILENT_MS = 700
        private const val LATE_MS = 280
        /** The soft beginning of the first word. */
        private const val LEAD_FRAMES = 3

        fun level(pcm: ByteArray): Double {
            val n = pcm.size / 2
            if (n == 0) return 0.0
            var sum = 0.0
            for (i in 0 until n) {
                val v = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF)).toShort().toDouble()
                sum += v * v
            }
            return sqrt(sum / n)
        }
    }
}
