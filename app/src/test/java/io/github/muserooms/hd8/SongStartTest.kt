package io.github.muserooms.hd8

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongStartTest {
    private val s = SongStart()

    @Test fun aSongAskedForInACallCloses() {
        assertFalse(s.see(0, null, false, null, 0))
        assertFalse(s.see(7, null, false, null, 1_000))
        assertTrue(s.see(7, "A", true, 200_000, 5_000))
        // 同じ曲の続報では、もう一度は閉じない。
        assertFalse(s.see(7, "A", true, 199_000, 6_000))
    }

    @Test fun aPausedSongPlayedInACallCloses() {
        s.see(0, "A", false, null, 0)
        assertTrue(s.see(7, "A", true, 100_000, 5_000))
    }

    @Test fun anotherSongInsteadOfThePlayingOneCloses() {
        s.see(0, "A", true, 200_000, 0)
        assertFalse(s.see(7, "A", true, 190_000, 10_000))
        assertTrue(s.see(7, "B", true, 200_000, 20_000))
    }

    @Test fun theNextSongByItselfDoesNotClose() {
        s.see(0, "A", true, 30_000, 0)
        assertFalse(s.see(7, "A", true, 20_000, 10_000))
        assertFalse(s.see(7, "B", true, 200_000, 30_100))
    }

    @Test fun thePlayingSongGoingOnAfterAGapDoesNotClose() {
        s.see(0, "A", true, 200_000, 0)
        assertFalse(s.see(7, "A", false, null, 1_000))
        assertFalse(s.see(7, "A", true, 199_000, 3_000))
    }

    @Test fun outsideACallNothingCloses() {
        assertFalse(s.see(0, "A", true, 200_000, 0))
        assertFalse(s.see(0, "B", true, 200_000, 1_000))
    }

    @Test fun aReplyIsHeardToItsEnd() {
        // 返事がなければ、すぐに閉じる。
        assertEquals(SpeechEnd.WAIT, SpeechEnd.next(100, null, false))
        assertEquals(SpeechEnd.CLOSE, SpeechEnd.next(600, null, false))
        // 話している間と、短い切れ目では閉じない。
        assertEquals(SpeechEnd.WAIT, SpeechEnd.next(5_000, 0, false))
        assertEquals(SpeechEnd.WAIT, SpeechEnd.next(5_000, 900, false))
        assertEquals(SpeechEnd.CLOSE, SpeechEnd.next(5_000, 1_000, false))
        // 次の話しかけがあれば、会話を続ける。
        assertEquals(SpeechEnd.KEEP, SpeechEnd.next(5_000, 1_000, true))
        assertEquals(SpeechEnd.CLOSE, SpeechEnd.next(20_000, 0, false))
    }
}
