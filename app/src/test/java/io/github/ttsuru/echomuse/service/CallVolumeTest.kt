package io.github.ttsuru.echomuse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallVolumeTest {
    @Test fun musicGoesDownToAThirdButNotSilent() {
        assertEquals(5, CallVolume.duckedIndex(15))
        assertEquals(3, CallVolume.duckedIndex(8))
        assertEquals(1, CallVolume.duckedIndex(2))
        assertEquals(1, CallVolume.duckedIndex(1))
        assertEquals(0, CallVolume.duckedIndex(0))
    }

    @Test fun voiceFollowsTheMusicLevel() {
        assertEquals(7, CallVolume.voiceIndexFor(15, 15, 1, 7))
        assertEquals(4, CallVolume.voiceIndexFor(8, 15, 1, 7))
        // Never below the voice stream's floor, even with the music at 0.
        assertEquals(1, CallVolume.voiceIndexFor(0, 15, 1, 7))
        assertEquals(7, CallVolume.voiceIndexFor(3, 0, 1, 7))
    }

    @Test fun nearestByLoudness() {
        val db = mapOf(1 to -40f, 2 to -30f, 3 to -20f, 4 to -10f, 5 to 0f)
        assertEquals(3, CallVolume.nearestIndex(-22f, 1, 5) { db.getValue(it) })
        assertEquals(1, CallVolume.nearestIndex(-60f, 1, 5) { db.getValue(it) })
        assertEquals(null, CallVolume.nearestIndex(-20f, 1, 5) { Float.NaN })
    }

    @Test fun restartBringsTheMusicBackOnlyIfUntouched() {
        assertEquals(12, CallVolume.recoveredIndex(current = 4, saved = 12, duckedTo = 4))
        // Someone set another level meanwhile: kept.
        assertEquals(null, CallVolume.recoveredIndex(current = 9, saved = 12, duckedTo = 4))
        assertEquals(null, CallVolume.recoveredIndex(current = 4, saved = -1, duckedTo = 4))
    }

    @Test fun selfChangeIsShort() {
        assertFalse(CallVolume.selfChange(now = Long.MAX_VALUE / 2))
        assertTrue(!CallVolume.ducked)
    }
}
