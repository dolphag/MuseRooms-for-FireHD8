package io.github.muserooms.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.zip.ZipInputStream

class WakeWishTest {
    @Test fun takesAPhraseThatCanBeLearned() {
        for ((phrase, reading) in listOf("ねえミューズ" to "ねえ ミューズ", "OKジャービス" to " オーケー　ジャービス ", "起きてポチ" to "おきて ポチ"))
            assertNull(phrase, WakeWish.of(phrase, reading).problem())
        assertEquals("オーケー ジャービス", WakeWish.of("x", " オーケー　ジャービス ").reading)
    }

    @Test fun saysWhyNot() {
        for ((phrase, reading) in listOf("ポチ" to "ポチ", "しゃちょう" to "しゃちょ", "" to "ねえ ミューズ", "ねえミューズ" to "ねえミューズ!", "muse" to "muse",
            "長い" to "ねえねえねえねえねえねえねえ", "a\nb" to "ねえ ミューズ", "ねえミューズ" to " "))
            assertNotNull("$phrase $reading", WakeWish.of(phrase, reading).problem())
    }

    @Test fun theOwnerWalksOnce() {
        val lines = WakeCourse.lines("w", listOf("w1", "w2"), listOf("a", "b", "c"))
        assertEquals(listOf("w", "w", "w", "w", "w", "w1", "w2", "a", "c", "w", "w", "w", "w", "w", "w1", "w2", "b"), lines.map { it.phrase })
        assertEquals(1, lines.zipWithNext().count { (a, b) -> a.place != b.place })
        assertEquals(mapOf("word" to 10, "sentences" to 4, "talk" to 3), lines.groupingBy { it.person }.eachCount())
    }

    @Test fun theZipIsWhatTheTrainerReads() {
        val wav = VoiceSamples.wav(ByteArray(2 * 2_400))
        val zip = WakeCourse.zip(WakeWish("ねえミューズ", "ねえ ミューズ"), mapOf("word" to listOf(wav, wav), "talk" to listOf(wav)))
        val found = LinkedHashMap<String, ByteArray>()
        ZipInputStream(zip.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; found[e.name] = z.readBytes() } }
        assertEquals(listOf("about.json", "word/01.wav", "word/02.wav", "talk/01.wav"), found.keys.toList())
        assertEquals("ねえ ミューズ", JSONObject(found["about.json"]!!.decodeToString()).getString("reading"))
        assertEquals(44 + 2 * 1_600, found["word/01.wav"]!!.size)
    }
}
