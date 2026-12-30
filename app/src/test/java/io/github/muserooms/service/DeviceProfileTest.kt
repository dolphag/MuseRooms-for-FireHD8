package io.github.muserooms.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {
    @Test fun fireHd8IsDescribedFromTheOs() {
        val p = DeviceProfile.of("onyx", "Fire HD 8 (10th Generation)", "Amazon", "KFONWI", "11")
        assertEquals("Fire HD 8 (10th Generation) (MuseRooms)", p.displayName)
        assertEquals("amazon-kfonwi", p.modelId)
        assertEquals("Amazon KFONWI", p.modelName)
        assertEquals("Android 11", p.os)
        assertFalse(p.isEchoShow)
        assertTrue(p.guideNote.contains("Echo Show"))
    }

    @Test fun echoShowKeepsTheOriginalProfile() {
        for (d in listOf("checkers", "cronos")) assertEquals(DeviceProfile.ECHO_SHOW_5, DeviceProfile.of(d, "x", "x", "x", "11"))
        assertEquals("", DeviceProfile.ECHO_SHOW_5.guideNote)
    }

    @Test fun oddValuesStayWithinTheSdkLimits() {
        val p = DeviceProfile.of(null, "寝室\n" + "あ".repeat(100), null, "\"型番\"", null)
        assertEquals("Android", p.modelName)
        assertEquals("android", p.modelId)
        assertTrue(p.displayName.length <= 64)
        assertFalse(p.displayName.contains('\n'))
        assertEquals("Android", p.os)
    }

    @Test fun theLongestGuideStillFits() {
        // 端末ガイドは 4096 バイトまで。日本語の文言と大きい画面でも、差し替えたガイドが収まることを確かめる。
        val p = DeviceProfile.of("onyx", "Fire HD 8 (10th Generation)", "Amazon", "KFONWI", "11")
        val xml = java.io.File("src/main/res/values-ja/strings.xml").readText()
        val first = Regex("<string name=\"chat_first_message\">([^<]*)</string>").find(xml)!!.groupValues[1]
        val base = MuseRoomsRuntime.buildDeviceDescription("test").guide!!.replace(ChatTargets.FIRST_MESSAGE, first)
        val adapted = p.adaptGuide(base)
        assertTrue(adapted != base)
        assertTrue("${adapted.toByteArray().size}", adapted.toByteArray().size + 1 <= DeviceProfile.MAX_GUIDE_BYTES)
        // 収まらないときは、元の文面のまま使う。
        val full = base + "x".repeat(DeviceProfile.MAX_GUIDE_BYTES + 100 - base.toByteArray().size)
        assertEquals(full, p.adaptGuide(full))
        assertEquals(base, DeviceProfile.ECHO_SHOW_5.adaptGuide(base))
    }
}
