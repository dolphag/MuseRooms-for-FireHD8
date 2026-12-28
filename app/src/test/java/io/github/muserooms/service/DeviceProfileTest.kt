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
        // 端末ガイドは 4096 バイトまで。差し替えた分だけ増やしても収まることを確かめる。
        val base = MuseRoomsRuntime.buildDeviceDescription("test").guide!!.toByteArray().size
        val e = DeviceProfile.ECHO_SHOW_5
        val p = DeviceProfile.of("onyx", "Fire HD 8 (10th Generation)", "Amazon", "KFONWI", "11")
        fun size(d: DeviceProfile) = (d.title + d.os + d.hardware + d.guideNote).toByteArray().size
        val xml = java.io.File("src/main/res/values-ja/strings.xml").readText()
        val first = Regex("<string name=\"chat_first_message\">([^<]*)</string>").find(xml)!!.groupValues[1]
        val extra = first.toByteArray().size - ChatTargets.FIRST_MESSAGE.toByteArray().size + 1 // 画面サイズが 1 文字長くなる分
        assertTrue("${base + size(p) - size(e) + extra}", base + size(p) - size(e) + extra <= 4096)
    }
}
