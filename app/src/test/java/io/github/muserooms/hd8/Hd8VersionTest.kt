package io.github.muserooms.hd8

import io.github.muserooms.BuildConfig
import io.github.muserooms.service.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Hd8VersionTest {
    @Test fun newerReleasesAreFound() {
        assertTrue(AppUpdater.isNewer("0.5.0-hd8-2", "0.5.0-hd8-1"))
        assertTrue(AppUpdater.isNewer("0.5.0-hd8-10", "0.5.0-hd8-9"))
        assertTrue(AppUpdater.isNewer("0.5.1-hd8-1", "0.5.0-hd8-9"))
        assertFalse(AppUpdater.isNewer("0.5.0-hd8-1", "0.5.0-hd8-1"))
        assertFalse(AppUpdater.isNewer("0.5.0-hd8-9", "0.5.1-hd8-1"))
    }

    @Test fun onlyThisForksFormIsRead() {
        val page = "https://github.com/x/y/releases/tag/"
        assertEquals("0.5.0-hd8-1", AppUpdater.versionOf(page + "v0.5.0-hd8-1"))
        for (v in listOf("0.5.0-hd8", "0.5.0-hd8-0", "0.5.0-hd8-1-rc", "0.5.0-hd8.1", "0.5.0-hd8-01", "0.5-hd8-1", "0.5.0-beta.1")) {
            assertNull(v, AppUpdater.versionOf(page + "v" + v))
            assertFalse(v, AppUpdater.isNewer(v, "0.1.0-hd8-1"))
        }
    }

    /** 番号が続けて上がるように、フォーク元の番号の 100 倍に足している。 */
    @Test fun thisBuildHasThisForksVersion() {
        assertNotNull(BuildConfig.VERSION_NAME, Hd8Version.parse(BuildConfig.VERSION_NAME))
        assertEquals(Hd8Version.parse(BuildConfig.VERSION_NAME)!!.last(), BuildConfig.VERSION_CODE % 100)
    }
}
