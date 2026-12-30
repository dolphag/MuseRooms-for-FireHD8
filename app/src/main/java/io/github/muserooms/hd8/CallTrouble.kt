package io.github.muserooms.hd8

import android.os.SystemClock
import io.github.muserooms.muse.protocol.HttpStatusException
import io.github.muserooms.muse.protocol.RealtimeCall
import io.github.muserooms.muse.protocol.VoiceCall
import io.github.muserooms.muse.protocol.VoiceCallEvent
import io.github.muserooms.service.CallDiagnostics
import io.github.muserooms.service.ErrorSeverity
import io.github.muserooms.service.MuseRoomsUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Muse が返事をしないまま会話が終わったとき、その理由を画面に出すための判定。
 *
 * フォーク元は、会話の失敗を状態に記録するだけで画面には出さない。ここは通話の要所から呼ばれ、
 * [notice] を [CallTroubleView] が表示する。
 *
 * SDK はサーバーのエラーの中身をほとんど捨てる。利用上限だと言い切れるのは、HTTP の応答に
 * そう書いてあるときだけなので、それ以外は「可能性がある」と伝える。
 */
internal object CallTrouble {
    enum class Kind { LIMIT, REFUSED, NO_REPLY, WAITING, NOT_CONNECTED, LOST }

    /** [id] は同じ種類が続いても表示し直すための通し番号。 */
    data class Notice(val kind: Kind, val id: Long)

    /** 話しかけてからこの時間、何も返ってこなければ会話の途中でも知らせる。 */
    const val WAIT_MS = 45_000L

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice
    private var lastId = 0L

    /** 1 回の通話の記録。 */
    internal class Record(val call: Long) {
        var ready = false
        var saidAt = 0L
        var replied = false
        var failedReply = false
        var warned = false
        var finished = false
        var failure: Kind? = null
    }
    private var record = Record(0L)

    @Synchronized private fun recordOf(call: Long): Record =
        if (record.call == call) record else Record(call).also { record = it }

    /** 通話のイベントを見てから、元の処理 [next] へ渡す。 */
    fun watch(call: Long, next: (VoiceCallEvent) -> Unit): (VoiceCallEvent) -> Unit = { event ->
        see(call, event, SystemClock.elapsedRealtime())
        next(event)
    }

    @Synchronized internal fun see(call: Long, event: VoiceCallEvent, now: Long) {
        val r = recordOf(call)
        when (event) {
            is VoiceCallEvent.Ready -> { r.ready = true; dismiss() }
            is VoiceCallEvent.UserTranscript -> if (event.text.isNotBlank()) { r.saidAt = now; r.replied = false }
            // 物音などで、Muse が発話として扱わなかった。
            is VoiceCallEvent.InputSuppressed -> r.saidAt = 0L
            is VoiceCallEvent.TranscriptDelta, is VoiceCallEvent.TranscriptDone, is VoiceCallEvent.AudioChunk -> {
                r.replied = true
                if (r.warned) { r.warned = false; dismiss() }
            }
            is VoiceCallEvent.ResponseDone -> if (event.status == "failed" && !r.replied) {
                r.failedReply = true
                note("call reply failed")
            }
            else -> Unit
        }
        if (r.saidAt > 0L && !r.replied && !r.warned && now - r.saidAt >= WAIT_MS) {
            r.warned = true
            show(Kind.WAITING)
        }
    }

    /** この通話で最後に話しかけた時刻。まだなら 0。 */
    @Synchronized fun saidAt(call: Long): Long = if (record.call == call) record.saidAt else 0L

    /** 通話が例外なしで終わった。 */
    @Synchronized fun finished(call: Long, session: RealtimeCall) {
        val r = recordOf(call)
        r.finished = true
        val warnings = (session as? VoiceCall)?.advisoryErrorCount ?: 0
        if (warnings > 0) note("call warnings $warnings")
        if (r.failedReply || (!r.replied && (r.saidAt > 0L || warnings > 0))) r.failure = Kind.NO_REPLY
    }

    /** 通話が例外で終わった。 */
    @Synchronized fun failed(call: Long, error: Throwable) {
        val r = recordOf(call)
        r.failure = kindOf(error, r.ready)
        note("call failure ${r.failure?.name?.lowercase()} ${summary(error)}")
    }

    /** 通話の後始末。端末や Muse の都合で終わったときだけ呼ばれ、人が切ったときは呼ばれない。 */
    @Synchronized fun ended(call: Long, state: MuseRoomsUiState) {
        val r = recordOf(call)
        val kind = r.failure
            ?: Kind.NOT_CONNECTED.takeIf { !r.finished && state.errorSeverity == ErrorSeverity.NETWORK_WARNING }
        if (kind != null) show(kind)
    }

    @Synchronized fun dismiss() { _notice.value = null }

    /** adb から表示だけを確かめる（モード名は hd8-limit など）。 */
    fun preview(mode: String) {
        val name = mode.removePrefix("hd8-").replace('-', '_').uppercase()
        if (mode.startsWith("hd8-")) Kind.entries.firstOrNull { it.name == name }?.let(::show)
    }

    @Synchronized private fun show(kind: Kind) { _notice.value = Notice(kind, ++lastId) }

    private fun note(line: String) = CallDiagnostics.note(line)

    private val HTTP = Regex("HTTP (\\d{3})")
    private val LIMIT_WORDS = Regex(
        "quota|(usage|rate|token|spend|daily|weekly|monthly|plan)[ _-]?limit|limit[ _-]?(reached|exceeded|hit)|" +
            "insufficient[ _-]?(credit|balance|fund|token)|out of (credit|token)|too many requests|利用上限|使用上限",
        RegexOption.IGNORE_CASE,
    )

    internal fun kindOf(error: Throwable, ready: Boolean): Kind {
        val status = statusOf(error)
        val body = (error as? HttpStatusException)?.body?.decodeToString().orEmpty()
        return when {
            status == 402 || status == 429 || LIMIT_WORDS.containsMatchIn(body) -> Kind.LIMIT
            ready -> Kind.LOST
            // SDK は、つながる前に Muse が返したエラーをこの文面だけにする。
            status in 400..499 || error.message == "Voice session failed" -> Kind.REFUSED
            else -> Kind.NOT_CONNECTED
        }
    }

    private fun statusOf(error: Throwable): Int =
        (error as? HttpStatusException)?.status
            ?: HTTP.find(error.message.orEmpty())?.groupValues?.get(1)?.toInt() ?: 0

    private val CODE = Regex("\"(?:code|type|backend_error_code)\"\\s*:\\s*\"([A-Za-z0-9_.-]{1,48})\"")

    /** 診断用の 1 行。会話や個人の情報が混ざらないよう、番号とエラーの識別子だけにする。 */
    internal fun summary(error: Throwable): String {
        val body = (error as? HttpStatusException)?.body?.decodeToString().orEmpty()
        val codes = CODE.findAll(body).map { it.groupValues[1] }.distinct().take(3).joinToString(",")
        return "${error.javaClass.simpleName} http=${statusOf(error)} code=${codes.ifEmpty { "-" }}"
    }
}
