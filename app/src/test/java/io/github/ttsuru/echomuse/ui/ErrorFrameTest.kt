package io.github.ttsuru.echomuse.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorFrameTest {
    @Test fun showsOnlyAtFirst() {
        assertTrue(errorFrameShows(true, 1_000, 1_000))
        assertTrue(errorFrameShows(true, 1_000, 1_000 + ERROR_FRAME_MS - 1))
        assertFalse(errorFrameShows(true, 1_000, 1_000 + ERROR_FRAME_MS))
    }

    @Test fun neverWithoutAnError() {
        assertFalse(errorFrameShows(false, 1_000, 1_000))
    }
}
