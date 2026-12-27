package io.github.ttsuru.echomuse.service

import org.junit.Assert.assertEquals
import org.junit.Test

class CallTranscriptTest {
    @Test fun finalTextReplacesDeltasAndCanArriveWithoutThem() {
        val transcript = CallTranscript()
        transcript.update("a", "par", false)
        assertEquals("part", transcript.update("a", "t", false))
        assertEquals("first", transcript.update("a", "first", true))
        assertEquals("first\n\nsecond", transcript.update("b", "second", true))
        assertEquals("first\n\nsecond", transcript.update("b", "second", true))
        assertEquals("x".repeat(2400), transcript.update("c", "x".repeat(2600), true))
    }

    @Test fun userLinesSitAboveALateReplyAndStayCountedAfterTrimming() {
        var t = 0L
        val transcript = CallTranscript { t }
        transcript.update("a", "answer", true)
        t = 1_000L
        assertEquals("${USER_LINE}question\n\nanswer", transcript.addUser("u1", "question"))
        t = 100_000L
        transcript.update("b", "y".repeat(2600), true)
        assertEquals(true, transcript.hasUserLine)
    }
}
