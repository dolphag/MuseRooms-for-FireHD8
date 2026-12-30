package io.github.muserooms.hd8

import android.os.SystemClock
import android.util.Log
import io.github.muserooms.service.BluetoothMusic
import io.github.muserooms.service.BluetoothMusicModel
import io.github.muserooms.service.BluetoothMusicState
import io.github.muserooms.service.CallPhase
import io.github.muserooms.service.DeviceProfile
import io.github.muserooms.service.MuseRoomsUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 会話で頼んだ曲が端末の音楽アプリで鳴り始めたら、会話を閉じて再生中カードを出す。
 *
 * 「Spotify で〇〇を再生して」は、Muse が端末のコマンドを使わずに Spotify 側で始める。
 * フォーク元はコマンドを使ったときだけ会話を閉じるので、ここでは鳴り始めたことから判断する。
 */
internal object MusicInCall {
    private const val TAG = "MuseRoomsTablet"
    /** Muse がこの時間黙ったら、話し終わったとみなす。 */
    const val QUIET_MS = 2_000L
    /** ここまで待っても話が続いていれば、会話をそのままにする。 */
    const val GIVE_UP_MS = 25_000L
    /** 頼んだときの言葉の文字起こしは遅れて届くので、この間の発言は新しい発言とみなさない。 */
    private const val LATE_WORDS_MS = 1_500L
    private const val STEP_MS = 200L

    private var scope: CoroutineScope? = null
    private var state: () -> MuseRoomsUiState = { MuseRoomsUiState() }
    private var close: (Long) -> Unit = {}
    private val watch = SongStart()
    private var closing: Job? = null

    fun start(scope: CoroutineScope, state: () -> MuseRoomsUiState, close: (Long) -> Unit) {
        this.scope = scope; this.state = state; this.close = close
    }

    /** 音楽の状態が変わるたびに呼ばれる。[call] は今の会話の番号で、会話中でなければ 0。 */
    @Synchronized fun follow(m: BluetoothMusicState, call: Long) {
        val now = SystemClock.elapsedRealtime()
        val left = m.durationMs?.let { d -> BluetoothMusicModel.position(m, now)?.let { d - it } }
        val key = BluetoothMusicModel.trackKey(m)
        val started = watch.see(call, key.takeIf { m.active }, m.active && m.playback == "playing", left, now)
        if (!started || !TabletMusic.playing || closing?.isActive == true) return
        Log.i(TAG, "music started in a call")
        closing = scope?.launch { finish(call, now) }
    }

    /**
     * Muse が操作の返事を話している途中なら、話し終わるまで待つ。会話を閉じてよければ true。
     * フォーク元は操作と同時に閉じるので、声が途中で切れる。Echo Show の動きは変えない。
     */
    suspend fun afterSpeech(call: Long): Boolean {
        if (DeviceProfile.current.isEchoShow) return true
        val startedAt = SystemClock.elapsedRealtime()
        var spokeAt = 0L
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val phase = state().callPhase
            if (phase == CallPhase.IDLE) return false
            if (phase == CallPhase.SPEAKING) spokeAt = now
            when (SpeechEnd.next(now - startedAt, spokeAt.takeIf { it > 0L }?.let { now - it }, CallTrouble.saidAt(call) > startedAt + LATE_WORDS_MS)) {
                SpeechEnd.CLOSE -> return true
                SpeechEnd.KEEP -> return false
                SpeechEnd.WAIT -> delay(100L)
            }
        }
    }

    private suspend fun finish(call: Long, startedAt: Long) {
        BluetoothMusic.showPlayer()
        var quietSince = SystemClock.elapsedRealtime()
        while (true) {
            delay(STEP_MS)
            val now = SystemClock.elapsedRealtime()
            val phase = state().callPhase
            if (phase == CallPhase.IDLE) return
            if (CallTrouble.saidAt(call) > startedAt + LATE_WORDS_MS || now - startedAt > GIVE_UP_MS || !TabletMusic.playing) {
                Log.i(TAG, "the call goes on")
                return
            }
            if (phase != CallPhase.LISTENING) quietSince = now
            if (now - quietSince >= QUIET_MS) break
        }
        close(call)
        BluetoothMusic.showPlayer(BluetoothMusicModel.CARD_FRONT_MS)
    }
}

/** 操作のあと、Muse の声を待つか、会話を閉じるか、続けるか。 */
internal enum class SpeechEnd {
    WAIT, CLOSE, KEEP;

    companion object {
        /** この間に話し始めなければ、返事はないとみなす。 */
        const val START_MS = 600L
        /** 声の切れ目を、話の終わりと間違えない長さ。 */
        const val QUIET_MS = 1_000L
        const val MOST_MS = 20_000L

        /** [waited] は操作からの時間、[quiet] は最後の声からの時間（まだ話していなければ null）。[saidMore] は次の話しかけ。 */
        fun next(waited: Long, quiet: Long?, saidMore: Boolean): SpeechEnd = when {
            saidMore -> KEEP
            waited >= MOST_MS -> CLOSE
            quiet == null -> if (waited >= START_MS) CLOSE else WAIT
            else -> if (quiet >= QUIET_MS) CLOSE else WAIT
        }
    }
}

/** 会話中に、頼まれた曲が鳴り始めたかどうか。Android に触れないので、テストで確かめられる。 */
internal class SongStart {
    private var call = 0L
    private var key: String? = null
    private var playing = false
    private var endsAt: Long? = null
    /** 会話の前から鳴っていた曲。同じ曲の再開は、頼まれた再生とみなさない。 */
    private var known: String? = null

    /** [left] は曲の残り時間。頼まれた曲が鳴り始めたときだけ true。 */
    fun see(call: Long, key: String?, playing: Boolean, left: Long?, now: Long): Boolean {
        if (call != this.call) {
            this.call = call
            known = this.key.takeIf { this.playing }
        }
        val ended = endsAt?.let { now >= it - END_MS } == true
        val changed = playing && key != null && key != known
        // 前の曲が最後まで進んで、次の曲に変わっただけ。
        val byItself = changed && this.playing && key != this.key && ended
        if (changed) known = key
        if (playing || key != this.key) endsAt = left?.let { now + it }.takeIf { playing }
        this.key = key; this.playing = playing
        return call != 0L && changed && !byItself
    }

    private companion object {
        /** 曲間のつなぎ（クロスフェード）は最長 12 秒。 */
        const val END_MS = 12_500L
    }
}
