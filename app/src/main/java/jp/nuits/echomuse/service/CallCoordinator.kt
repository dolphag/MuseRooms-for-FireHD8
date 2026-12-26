package jp.nuits.echomuse.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import jp.nuits.muse.protocol.CallSilenceTimer
import jp.nuits.muse.protocol.VoiceCallEvent
import jp.nuits.muse.rtc.VideoCallEvent

internal class CallCoordinator(
    private val _state: MutableStateFlow<EchoMuseUiState>,
    private val active: () -> Boolean,
    private val silenceTimer: CallSilenceTimer,
    /** The user's first words were only an end word ("never mind"): close the call. */
    private val onEndWord: () -> Unit = {},
    private val playReady: () -> Unit,
) {
    private val transcript = CallTranscript()

    private fun ready(transport: String? = null) {
        CallDiagnostics.record("call", if (transport == null) "voice_ready" else "video_ready")
        playReady()
        _state.update {
            if (active() && it.callPhase != CallPhase.IDLE)
                it.copy(callPhase = CallPhase.LISTENING, videoTransport = transport ?: it.videoTransport)
            else it
        }
    }

    fun onVoice(ev: VoiceCallEvent) {
        if (!active()) return
        when (ev) {
            is VoiceCallEvent.Ready -> ready()
            is VoiceCallEvent.WorkingChanged -> {
                _state.update { s ->
                    if (!active() || s.callPhase == CallPhase.IDLE) s
                    else if (ev.working && s.callPhase != CallPhase.SPEAKING) s.copy(callPhase = CallPhase.THINKING)
                    else if (!ev.working && s.callPhase == CallPhase.THINKING) s.copy(callPhase = CallPhase.LISTENING)
                    else s
                }
            }
            is VoiceCallEvent.TranscriptDelta -> {
                val cleaned = sanitizeDisplayText(ev.text)
                val textNow = transcript.update(ev.responseId, cleaned, final = false)
                silenceTimer.reply(transcript.lastReply.takeLast(32))
                _state.update { s ->
                    if (active() && s.callPhase != CallPhase.IDLE)
                        s.copy(callPhase = CallPhase.SPEAKING, transcriptText = textNow)
                    else s
                }
            }
            is VoiceCallEvent.TranscriptDone -> {
                val cleaned = sanitizeDisplayText(ev.text)
                if (cleaned.isNotEmpty()) {
                    silenceTimer.reply(cleaned)
                    val textNow = transcript.update(ev.responseId, cleaned, final = true)
                    _state.update { s ->
                        if (active() && s.callPhase != CallPhase.IDLE) s.copy(transcriptText = textNow) else s
                    }
                }
            }
            is VoiceCallEvent.UserTranscript -> {
                val cleaned = sanitizeDisplayText(ev.text)
                // "Hey Muse ... never mind": the first words being only an end word close
                // the call before the conversation card opens for nothing.
                val endWord = EndWords.matches(cleaned, first = !transcript.hasUserLine)
                if (endWord) {
                    CallDiagnostics.record("call", "end_word")
                    onEndWord()
                }
                if (cleaned.isNotEmpty() && !endWord) {
                    CallDiagnostics.record("call", "user_transcript")
                    val textNow = transcript.addUser(ev.itemId, cleaned)
                    _state.update { s ->
                        if (active() && s.callPhase != CallPhase.IDLE) s.copy(transcriptText = textNow) else s
                    }
                }
            }
            is VoiceCallEvent.AudioLevel -> {
                _state.update { s ->
                    if (!active() || s.callPhase == CallPhase.IDLE) s
                    else {
                        val nextPhase = when {
                            ev.speaking -> CallPhase.SPEAKING
                            s.callPhase == CallPhase.SPEAKING -> CallPhase.LISTENING
                            else -> s.callPhase
                        }
                        s.copy(micRms = ev.micRms, callPhase = nextPhase)
                    }
                }
            }
            is VoiceCallEvent.PlaybackFlushed -> {
                _state.update { s ->
                    if (active() && s.callPhase != CallPhase.IDLE) {
                        s.copy(callPhase = CallPhase.LISTENING)
                    } else s
                }
            }
            is VoiceCallEvent.ResponseStarted,
            is VoiceCallEvent.ResponseDone,
            is VoiceCallEvent.AudioChunk,
            VoiceCallEvent.InputSuppressed -> Unit
        }
    }

    fun onVideo(ev: VideoCallEvent) {
        if (!active()) return
        when (ev) {
            is VideoCallEvent.Connected -> ready(ev.transport)
            is VideoCallEvent.VideoFrame -> {
                _state.update { s ->
                    if (active() &&
                        s.callPhase != CallPhase.IDLE &&
                        (s.liveVideoWidth != ev.width || s.liveVideoHeight != ev.height)
                    ) {
                        s.copy(liveVideoWidth = ev.width, liveVideoHeight = ev.height)
                    } else s
                }
            }
            is VideoCallEvent.AudioLevel -> {
                _state.update { s ->
                    if (!active() || s.callPhase == CallPhase.IDLE) s
                    else {
                        val nextPhase = if (ev.speaking) CallPhase.SPEAKING else CallPhase.LISTENING
                        s.copy(micRms = ev.micRms, callPhase = nextPhase)
                    }
                }
            }
        }
    }
}

/**
 * The captions: Muse's replies and what the user said, oldest first. User lines start with
 * [USER_LINE] so the screen can set them apart.
 */
internal class CallTranscript(private val now: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    private class Line(val user: Boolean, val key: String, var text: String, val at: Long)
    private val lines = ArrayList<Line>()
    private var anonymous = 0L

    /** The reply being spoken now, for the silence timer. */
    var lastReply = ""
        private set
    /** Whether the user has said anything this call; trimming old captions does not undo it. */
    var hasUserLine = false
        private set

    fun update(id: String?, text: String, final: Boolean): String {
        val key = id?.let { "id:$it" } ?: "anonymous:$anonymous"
        val line = lines.lastOrNull { !it.user && it.key == key } ?: Line(false, key, "", now()).also { lines.add(it) }
        line.text = (if (final) text else line.text + text).takeLast(2400)
        lastReply = line.text
        if (id == null && final) anonymous++
        return render()
    }

    fun addUser(id: String?, text: String): String {
        hasUserLine = true
        val said = Line(true, "user:$id", text, now())
        // Muse often starts answering before the words it heard arrive; then they belong above that reply.
        val last = lines.lastOrNull()
        if (last != null && !last.user && said.at - last.at < USER_CAPTION_LATE_MS) lines.add(lines.size - 1, said)
        else lines.add(said)
        return render()
    }

    private fun shown(l: Line) = if (l.user) "$USER_LINE${l.text}" else l.text

    private fun render(): String {
        while (lines.size > 1 && lines.drop(1).sumOf { shown(it).length + 2 } >= 2400) lines.removeAt(0)
        return lines.joinToString("\n\n") { shown(it) }.takeLast(2400)
    }
}

internal fun sanitizeDisplayText(raw: String): String =
    buildString(raw.length) {
        for (ch in raw) {
            if (ch == '\n' || ch == '\t' || ch.code >= 0x20) append(ch)
        }
    }
