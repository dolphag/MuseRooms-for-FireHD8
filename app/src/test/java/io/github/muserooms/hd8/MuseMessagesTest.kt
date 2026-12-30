package io.github.muserooms.hd8

import io.github.muserooms.service.DeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class MuseMessagesTest {
    private fun told(folder: String): Map<String, String> {
        val all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$folder/hd8.xml")).getElementsByTagName("string")
        return (0 until all.length).map { all.item(it) }.associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
            .filterKeys { it.startsWith("hd8_told_") }
    }

    @Test fun theOriginalHistoryIsNamedOnlyWhenItsVersionChanged() {
        assertNull(MuseMessages.historySince("0.5.0-hd8-1", "0.5.0-hd8-2"))
        assertNull(MuseMessages.historySince("0.5.0", "0.5.0-hd8-1"))
        assertNull(MuseMessages.historySince(null, "0.5.0-hd8-1"))
        assertEquals("0.5.0", MuseMessages.historySince("0.5.0-hd8-3", "0.6.0-hd8-1"))
        assertEquals("next", Hd8Version.base("next"))
    }

    @Test fun theMessagesNameThisDeviceInBothLanguages() {
        val me = DeviceProfile.of("onyx", "Fire HD 8 (10th Generation)", "Amazon", "KFONWI", "11").name
        assertEquals("Fire HD 8 (10th Generation)", me)
        val slots = Regex("""%\d\\${'$'}s""")
        val en = told("values")
        val ja = told("values-ja")
        assertEquals(en.keys, ja.keys)
        for ((name, text) in ja) {
            assertEquals(name, slots.findAll(en.getValue(name)).map { it.value }.toSet(), slots.findAll(text).map { it.value }.toSet())
            assertFalse(name, "Echo Show" in text || "Echo Show" in en.getValue(name))
        }
        val line = ja.getValue("hd8_told_update_from").format(me, "0.5.0-hd8-3", "0.5.0-hd8-2")
        assertEquals("Fire HD 8 (10th Generation)のMuseRoomsをv0.5.0-hd8-2からv0.5.0-hd8-3に更新しました。", line)
        val notice = ja.getValue("hd8_told_notice").format(me, "news", "今日のニュース", "left", "card", "07:00", "10:00")
        assertTrue("name \\\"news\\\"" in notice && "side left" in notice && "from 07:00" in notice && "to 10:00" in notice)
    }
}
