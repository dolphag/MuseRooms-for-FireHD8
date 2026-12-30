package io.github.muserooms.hd8

import android.media.session.PlaybackState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletMusicTest {
    @Test fun ownAndSystemSessionsAreNotPlayers() {
        val own = "io.github.muserooms"
        assertTrue(TabletMusic.isPlayer("com.spotify.music", own))
        for (p in listOf(own, "com.android.bluetooth", "com.android.server.telecom")) assertFalse(TabletMusic.isPlayer(p, own))
    }

    @Test fun thePhoneKeepsTheControlsUnlessTheTabletPlays() {
        assertTrue(TabletMusic.useTablet(phoneConnected = false, tabletPlaying = false))
        assertTrue(TabletMusic.useTablet(phoneConnected = true, tabletPlaying = true))
        assertFalse(TabletMusic.useTablet(phoneConnected = true, tabletPlaying = false))
    }

    @Test fun bufferingCountsAsPlaying() {
        assertTrue(TabletMusic.isPlaying(PlaybackState.STATE_PLAYING))
        assertTrue(TabletMusic.isPlaying(PlaybackState.STATE_BUFFERING))
        assertFalse(TabletMusic.isPlaying(PlaybackState.STATE_PAUSED))
        assertFalse(TabletMusic.isPlaying(null))
    }
}
