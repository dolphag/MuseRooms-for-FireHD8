package io.github.ttsuru.echomuse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test fun newerVersions() {
        assertTrue(AppUpdater.isNewer("0.1.3", "0.1.2"))
        assertTrue(AppUpdater.isNewer("0.2.0", "0.1.9"))
        assertTrue(AppUpdater.isNewer("1.0.0", "0.10.10"))
        assertTrue(AppUpdater.isNewer("0.1.10", "0.1.9"))
        assertFalse(AppUpdater.isNewer("0.1.2", "0.1.2"))
        assertFalse(AppUpdater.isNewer("0.1.1", "0.1.2"))
        assertFalse(AppUpdater.isNewer("0.1.3-rc1", "0.1.2"))
        assertFalse(AppUpdater.isNewer("0.1", "0.1.2"))
        assertFalse(AppUpdater.isNewer("0.01.3", "0.1.2"))
    }

    @Test fun checksumLines() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val sums = "$a  echo-muse-v0.1.3.apk\n$b *other.apk\n"
        assertEquals(a, AppUpdater.checksumFor(sums, "echo-muse-v0.1.3.apk"))
        assertEquals(b, AppUpdater.checksumFor(sums, "other.apk"))
        assertNull(AppUpdater.checksumFor(sums, "missing.apk"))
        assertNull(AppUpdater.checksumFor("short  x.apk", "x.apk"))
    }

    private fun asset(name: String, url: String) = """{"name":"$name","browser_download_url":"$url"}"""

    @Test fun releaseAssets() {
        val base = "https://github.com/ttsuru/echo-muse/releases/download/v0.1.3/"
        val json = """{"tag_name":"v0.1.3","draft":false,"prerelease":false,"assets":[
            ${asset("echo-muse-v0.1.3.apk", base + "echo-muse-v0.1.3.apk")},${asset("SHA256SUMS", base + "SHA256SUMS")}]}"""
        val r = AppUpdater.parseRelease(json)!!
        assertEquals("0.1.3", r.version)
        assertEquals("echo-muse-v0.1.3.apk", r.apkName)
        assertEquals(base + "SHA256SUMS", r.sumsUrl)
    }

    @Test fun releasesItCannotUse() {
        val base = "https://github.com/x/y/releases/download/v1.0.0/"
        val ok = """${asset("a.apk", base + "a.apk")},${asset("SHA256SUMS", base + "SHA256SUMS")}"""
        assertNull(AppUpdater.parseRelease("""{"tag_name":"v1.0.0","prerelease":true,"assets":[$ok]}"""))
        assertNull(AppUpdater.parseRelease("""{"tag_name":"latest","assets":[$ok]}"""))
        assertNull(AppUpdater.parseRelease("""{"tag_name":"v1.0.0","assets":[${asset("a.apk", base + "a.apk")}]}"""))
        // Assets served from anywhere but github.com are ignored.
        assertNull(AppUpdater.parseRelease("""{"tag_name":"v1.0.0","assets":[${asset("a.apk", "https://evil.example/a.apk")},${asset("SHA256SUMS", base + "SHA256SUMS")}]}"""))
        assertNull(AppUpdater.parseRelease("not json"))
    }
}
