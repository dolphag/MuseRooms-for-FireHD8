package io.github.ttsuru.echomuse.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceNavigationTest {
    @Test fun musePagesAndSignInSitesOverHttps() {
        listOf("muse.ai", "www.muse.ai", "www.facebook.com", "accounts.google.com", "appleid.apple.com", "auth.meta.com", "MUSE.AI.")
            .forEach { assertTrue(it, SpaceControls.mayNavigate("https", it)) }
    }

    @Test fun nothingElse() {
        assertFalse(SpaceControls.mayNavigate("http", "muse.ai"))
        assertFalse(SpaceControls.mayNavigate("intent", "muse.ai"))
        assertFalse(SpaceControls.mayNavigate("https", null))
        listOf("example.com", "muse.ai.example.com", "notmuse.ai", "evilfacebook.com", "192.168.0.1")
            .forEach { assertFalse(it, SpaceControls.mayNavigate("https", it)) }
    }
}
