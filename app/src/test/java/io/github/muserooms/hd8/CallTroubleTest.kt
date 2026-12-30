package io.github.muserooms.hd8

import io.github.muserooms.hd8.CallTrouble.Kind
import io.github.muserooms.muse.protocol.HttpStatusException
import io.github.muserooms.muse.protocol.RealtimeCall
import io.github.muserooms.muse.protocol.VoiceCallEvent
import io.github.muserooms.muse.protocol.VoicePcmSink
import io.github.muserooms.muse.protocol.VoicePcmSource
import io.github.muserooms.service.ErrorSeverity
import io.github.muserooms.service.MuseRoomsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.IOException

class CallTroubleTest {
    private object Session : RealtimeCall {
        override val admissionSent = true
        override suspend fun run(source: VoicePcmSource, sink: VoicePcmSink, realtimeInput: Boolean) = ""
        override suspend fun bargeIn() = Unit
        override fun requestHangup(reason: String) = Unit
    }
    private val calm = MuseRoomsUiState()
    private val shown get() = CallTrouble.notice.value?.kind
    private fun http(status: Int, body: String = "") = HttpStatusException(status, body.toByteArray())
    private fun said(call: Long, at: Long) = CallTrouble.see(call, VoiceCallEvent.UserTranscript("i", "今日の天気は"), at)
    private var call = 0L

    @Before fun fresh() { CallTrouble.dismiss(); call = nextCall++ }

    @Test fun limitIsNamedOnlyWhenTheAnswerSaysSo() {
        assertEquals(Kind.LIMIT, CallTrouble.kindOf(http(429), false))
        assertEquals(Kind.LIMIT, CallTrouble.kindOf(http(402), false))
        assertEquals(Kind.LIMIT, CallTrouble.kindOf(http(403, """{"error":{"code":"usage_limit_reached"}}"""), false))
        assertEquals(Kind.LIMIT, CallTrouble.kindOf(http(500, """{"message":"Quota used up"}"""), false))
        assertEquals(Kind.LIMIT, CallTrouble.kindOf(IOException("call join failed (HTTP 429)"), false))
        assertEquals(Kind.REFUSED, CallTrouble.kindOf(http(403, """{"code":"forbidden"}"""), false))
        assertEquals(Kind.REFUSED, CallTrouble.kindOf(IOException("Voice session failed"), false))
        assertEquals(Kind.LOST, CallTrouble.kindOf(IOException("Voice session failed"), true))
        assertEquals(Kind.NOT_CONNECTED, CallTrouble.kindOf(IOException("timeout"), false))
        assertEquals(Kind.NOT_CONNECTED, CallTrouble.kindOf(http(503), false))
    }

    @Test fun aRefusedCallIsShown() {
        CallTrouble.failed(call, http(429)); CallTrouble.ended(call, calm)
        assertEquals(Kind.LIMIT, shown)
    }

    @Test fun aCallThatNeverConnectedIsShown() {
        CallTrouble.ended(call, calm.copy(errorSeverity = ErrorSeverity.NETWORK_WARNING, errorMessage = "x"))
        assertEquals(Kind.NOT_CONNECTED, shown)
    }

    @Test fun wordsWithoutAnAnswerAreShown() {
        CallTrouble.see(call, VoiceCallEvent.Ready, 0)
        said(call, 1_000)
        CallTrouble.finished(call, Session); CallTrouble.ended(call, calm)
        assertEquals(Kind.NO_REPLY, shown)
    }

    @Test fun anAnsweredOrSilentCallShowsNothing() {
        said(call, 1_000)
        CallTrouble.see(call, VoiceCallEvent.TranscriptDelta("r", "晴れです"), 2_000)
        CallTrouble.finished(call, Session); CallTrouble.ended(call, calm)
        assertNull(shown)
        val silent = nextCall++
        CallTrouble.see(silent, VoiceCallEvent.Ready, 0)
        CallTrouble.finished(silent, Session); CallTrouble.ended(silent, calm)
        assertNull(shown)
        // 物音として扱われた発話には、返事がなくてよい。
        val noise = nextCall++
        said(noise, 0); CallTrouble.see(noise, VoiceCallEvent.InputSuppressed, 10)
        CallTrouble.finished(noise, Session); CallTrouble.ended(noise, calm)
        assertNull(shown)
    }

    @Test fun aLongWaitIsShownOnceAndGoesWhenMuseAnswers() {
        val level = VoiceCallEvent.AudioLevel(0, false)
        said(call, 1_000)
        CallTrouble.see(call, level, 1_000 + CallTrouble.WAIT_MS - 1)
        assertNull(shown)
        CallTrouble.see(call, level, 1_000 + CallTrouble.WAIT_MS)
        assertEquals(Kind.WAITING, shown)
        CallTrouble.dismiss()
        CallTrouble.see(call, level, 2_000 + CallTrouble.WAIT_MS)
        assertNull(shown)
        CallTrouble.see(call, VoiceCallEvent.TranscriptDelta("r", "お待たせ"), 3_000 + CallTrouble.WAIT_MS)
        CallTrouble.finished(call, Session); CallTrouble.ended(call, calm)
        assertNull(shown)
    }

    @Test fun anEarlierCallDoesNotLeakIntoTheNext() {
        said(call, 0)
        val next = nextCall++
        CallTrouble.finished(next, Session); CallTrouble.ended(next, calm)
        assertNull(shown)
    }

    @Test fun diagnosticsKeepOnlyTheErrorsName() {
        val line = CallTrouble.summary(http(429, """{"error":{"code":"usage_limit","message":"hello me@example.com"}}"""))
        assertEquals("HttpStatusException http=429 code=usage_limit", line)
        assertFalse(line.contains("example"))
    }

    private companion object { var nextCall = 1L }
}
