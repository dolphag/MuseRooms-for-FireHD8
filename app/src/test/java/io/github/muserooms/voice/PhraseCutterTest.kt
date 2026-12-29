package io.github.muserooms.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** Sound for the tests: a tone of a loudness, in frames of 20 ms. */
internal fun tone(ms: Int, loud: Int): List<ByteArray> = List(ms / 20) { f ->
    ByteArray(960).also { b ->
        for (i in 0 until 480) {
            val v = (loud * sin(2 * PI * 200 * (f * 480 + i) / 24_000)).toInt()
            b[2 * i] = v.toByte(); b[2 * i + 1] = (v shr 8).toByte()
        }
    }
}

class PhraseCutterTest {
    private fun hear(vararg parts: List<ByteArray>) = PhraseCutter().let { c -> parts.toList().flatten().mapNotNull(c::hear) }
    private val room = tone(1_000, 80)

    @Test fun aPhraseComesOutWholeWithSomeOfTheRoomAround() {
        val heard = hear(room, tone(800, 4_000), room).single() as PhraseCutter.Heard.Phrase
        val ms = heard.pcm.size / 48
        // 800 ms of speech, 340 ms before it (400 with its first 60) and 450 ms after.
        assertTrue("$ms", ms in 1_500..1_700)
    }

    @Test fun aShortGapDoesNotSplitIt() {
        assertEquals(1, hear(room, tone(300, 4_000), tone(200, 80), tone(500, 4_000), room).size)
    }

    @Test fun twoPhrasesAreTwo() {
        assertEquals(2, hear(room, tone(700, 4_000), room, tone(700, 4_000), room).count { it is PhraseCutter.Heard.Phrase })
    }

    @Test fun whatIsNoPhraseIsNamed() {
        fun fault(vararg parts: List<ByteArray>) = (hear(*parts).first() as PhraseCutter.Heard.Unusable).fault
        assertEquals(PhraseCutter.Fault.SHORT, fault(room, tone(120, 4_000), room))
        assertEquals(PhraseCutter.Fault.LONG, fault(room, tone(4_000, 4_000)))
        assertEquals(PhraseCutter.Fault.TOO_LOUD, fault(room, tone(800, 60_000).map { f -> clip() }, room))
    }

    private fun clip() = ByteArray(960) { i -> if (i % 2 == 0) 0xFF.toByte() else 0x7F }

    @Test fun aQuietRoomAloneIsNothing() { assertTrue(hear(room, tone(3_000, 100), room).isEmpty()) }

    @Test fun musicThatStaysOnBecomesTheRoom() {
        val heard = hear(room, tone(8_000, 2_000), tone(800, 12_000), tone(1_000, 2_000))
        assertTrue(heard.last() is PhraseCutter.Heard.Phrase)
    }
}
