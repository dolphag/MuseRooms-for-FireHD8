package io.github.muserooms.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicHoldTest {
    private var now = 1_000L
    private val hold = MusicHold { now }

    @Test fun musicShowsAgainWhenItStartsWellAfterTheCall() {
        hold.follow(true); hold.follow(false)
        now += MusicHold.GRACE_MS + 1
        hold.follow(false) // drawn again: the time since the call still counts from its end
        assertTrue(hold.held)
        hold.onMusicStarted()
        assertFalse(hold.held)
    }

    @Test fun theRingtoneStartingAgainIsNotMusic() {
        hold.follow(true); hold.onMusicStarted()
        hold.follow(false); hold.onMusicStarted()
        assertTrue(hold.held)
    }

    @Test fun withoutACallNothingIsHeld() {
        hold.follow(false); hold.onMusicStarted()
        assertFalse(hold.held)
    }
}
