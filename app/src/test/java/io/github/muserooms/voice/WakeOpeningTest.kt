package io.github.muserooms.voice

import io.github.muserooms.voice.WakeOpening.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeOpeningTest {
    private fun frame(level: Int) = ByteArray(1920).also { for (i in 0 until 960) { it[2 * i] = level.toByte(); it[2 * i + 1] = (level shr 8).toByte() } }
    private fun frames(count: Int, level: Int) = List(count) { frame(level) }
    /** The room, the word, and the 120 ms it takes to be recognized. */
    private fun word(after: Int = QUIET) = frames(8, QUIET) + frames(21, LOUD) + frames(3, after)
    private fun ask(before: List<ByteArray>, then: List<ByteArray>): Pair<Int, Answer> {
        val opening = WakeOpening(before, 40)
        then.forEachIndexed { i, f -> opening.hear(f).let { if (it != Answer.Wait) return i + 1 to it } }
        return then.size to Answer.Wait
    }

    @Test fun theWordAloneGetsTheSound() {
        val (after, answer) = ask(word(), frames(40, QUIET))
        assertEquals(Answer.Silent, answer)
        assertEquals(17, after)
    }

    @Test fun wordsAfterAShortPauseAreSentFromTheirStartWithoutTheWakeWord() {
        for (gap in 0..12) {
            val (after, answer) = ask(word(), frames(gap, QUIET) + frames(20, LOUD))
            assertEquals("gap $gap", gap + 2, after)
            val sent = (answer as Answer.Speaking).frames
            assertEquals(listOf(QUIET, QUIET, QUIET, LOUD, LOUD), sent.map { WakeOpening.level(it).toInt() })
        }
    }

    @Test fun withoutAPauseEverythingIsSent() {
        val before = word(LOUD)
        val (after, answer) = ask(before, frames(20, LOUD))
        assertEquals(10, after)
        assertEquals(before.size + 10, (answer as Answer.Speaking).frames.size)
    }

    @Test fun aClickIsNoSpeech() {
        assertEquals(Answer.Silent, ask(word(), frames(3, QUIET) + frames(1, LOUD) + frames(20, QUIET)).second)
    }

    @Test fun aLoudRoomLosesNothing() {
        val music = frames(32, 2_500)
        assertTrue(ask(music, frames(30, 2_500)).second is Answer.Speaking)
        // Steady noise under the voice is still a pause.
        assertEquals(Answer.Silent, ask(frames(8, 500) + frames(21, LOUD) + frames(3, 500), frames(30, 600)).second)
    }

    private companion object { const val QUIET = 40; const val LOUD = 3_000 }
}
