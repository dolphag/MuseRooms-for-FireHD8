package io.github.muserooms.hd8

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayGuardTest {
    private val g = PlayGuard()

    @Test fun aStopRightAfterPlayIsUndoneOnce() {
        g.asked(3, 0)
        assertFalse(g.see(playing = false, paused = true, orders = 3, now = 50))
        assertFalse(g.see(playing = true, paused = false, orders = 3, now = 100))
        assertTrue(g.see(playing = false, paused = true, orders = 3, now = 1_100))
        assertFalse(g.see(playing = true, paused = false, orders = 3, now = 1_500))
        assertFalse(g.see(playing = false, paused = true, orders = 3, now = 2_000))
    }

    @Test fun anOrderFromHereIsKept() {
        g.asked(3, 0)
        g.see(playing = true, paused = false, orders = 3, now = 100)
        assertFalse(g.see(playing = false, paused = true, orders = 4, now = 1_100))
    }

    @Test fun aLaterStopIsKept() {
        g.asked(3, 0)
        g.see(playing = true, paused = false, orders = 3, now = 100)
        assertFalse(g.see(playing = false, paused = true, orders = 3, now = PlayGuard.WINDOW_MS))
    }

    @Test fun nothingAskedNothingPlays() {
        assertFalse(g.see(playing = true, paused = false, orders = 0, now = 10))
        assertFalse(g.see(playing = false, paused = true, orders = 0, now = 20))
    }
}
