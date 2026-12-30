package io.github.muserooms.hd8

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.service.BluetoothMusic
import io.github.muserooms.service.DeviceProfile
import io.github.muserooms.service.MediaAccessService
import io.github.muserooms.service.MuseRoomsRuntime
import org.json.JSONObject

/**
 * 端末に入れた音楽アプリ（Spotify など）を、再生中カードと Muse から操作できるようにする。
 *
 * 音楽アプリのメディアセッションを見張り、[io.github.muserooms.service.BluetoothMusic] に渡す。
 * カード、音量、音声コマンドは、スマートフォンの音楽と同じ処理をそのまま使う。
 * 使うには「通知へのアクセス」の許可が必要。通知の中身は読まない。曲名はログに出さない。
 */
internal object TabletMusic {
    private const val TAG = "MuseRoomsTablet"
    /** 端末の音楽アプリではないセッション。 */
    private val NOT_PLAYERS = setOf("com.android.bluetooth", "com.android.server.telecom")

    private val main = Handler(Looper.getMainLooper())
    private var context: Context? = null
    private var onChange: () -> Unit = {}
    private var listening = false
    private val watched = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

    /** 今の音楽アプリ。なければ null。 */
    @Volatile var current: MediaController? = null
        private set
    /** 今の曲。読むたびに画像が作り直されないよう、変わったときだけ読む。 */
    @Volatile var metadata: MediaMetadata? = null
        private set
    @Volatile var playing = false
        private set

    /** [changed] は、曲や再生状態が変わるたびにメインスレッドで呼ばれる。 */
    fun start(ctx: Context, changed: () -> Unit) {
        context = ctx.applicationContext
        onChange = changed
        refresh()
    }

    /** セッションを見張り始める。許可がまだなら何もせず、許可されたときに [MediaAccessService] から呼ばれる。 */
    fun refresh() {
        main.post {
            val ctx = context ?: return@post
            if (DeviceProfile.current.isEchoShow) return@post
            val manager = ctx.getSystemService(MediaSessionManager::class.java) ?: return@post
            val access = ComponentName(ctx, MediaAccessService::class.java)
            try {
                if (!listening) {
                    manager.addOnActiveSessionsChangedListener({ follow(ctx, it.orEmpty()) }, access, main)
                    listening = true
                }
                follow(ctx, manager.getActiveSessions(access))
            } catch (_: SecurityException) {
                Log.i(TAG, "no notification access yet")
            }
        }
    }

    private fun follow(ctx: Context, sessions: List<MediaController>) {
        val players = sessions.filter { isPlayer(it.packageName, ctx.packageName) }
        val tokens = players.map { it.sessionToken }.toSet()
        watched.keys.filter { it !in tokens }.forEach { t -> watched.remove(t)?.let { (c, cb) -> c.unregisterCallback(cb) } }
        for (c in players) if (c.sessionToken !in watched) {
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = choose()
                override fun onMetadataChanged(m: MediaMetadata?) { if (current?.sessionToken == c.sessionToken) metadata = m; choose() }
                override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) = onChange()
                override fun onSessionDestroyed() { watched.remove(c.sessionToken); choose() }
            }
            c.registerCallback(callback, main)
            watched[c.sessionToken] = c to callback
        }
        choose()
    }

    /** 再生中のアプリ、なければ直前まで使っていたアプリを選ぶ。 */
    private fun choose() {
        val all = watched.values.map { it.first }
        val was = current
        val next = all.firstOrNull { isPlaying(it.playbackState?.state) }
            ?: all.firstOrNull { it.sessionToken == was?.sessionToken }
            ?: all.firstOrNull { it.metadata != null }
        if (next?.sessionToken != was?.sessionToken) {
            metadata = next?.metadata
            Log.i(TAG, "player: ${next?.packageName ?: "none"}")
        }
        current = next
        playing = isPlaying(next?.playbackState?.state)
        keepPlaying(next)
        onChange()
    }

    private val guard = PlayGuard()

    /** 声で「再生して」と頼まれて、[c] に再生を伝えた。 */
    fun playAsked(c: MediaController) {
        if (c.sessionToken == current?.sessionToken) guard.asked(BluetoothMusic.orders, SystemClock.elapsedRealtime())
    }

    private fun keepPlaying(c: MediaController?) {
        val paused = c?.playbackState?.state == PlaybackState.STATE_PAUSED
        if (!guard.see(playing, paused, BluetoothMusic.orders, SystemClock.elapsedRealtime())) return
        // 電話のために止まったのなら、そのままにする。
        if (MuseRoomsRuntime.state.value.phoneCalls.busy) return
        Log.i(TAG, "stopped from outside right after play: playing again")
        c?.transportControls?.play()
    }

    /** 今、カードと Muse が操作する音楽アプリ。スマートフォンを操作するときは null。 */
    fun active(phoneConnected: Boolean): MediaController? = current?.takeIf { useTablet(phoneConnected, playing) }

    fun isPlayer(pkg: String, own: String) = pkg != own && pkg !in NOT_PLAYERS

    fun isPlaying(state: Int?) = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

    /** スマートフォンがつながっているときは、端末のアプリが鳴っている間だけ端末を優先する。 */
    fun useTablet(phoneConnected: Boolean, tabletPlaying: Boolean) = !phoneConnected || tabletPlaying

    /** カードに出すアプリ名。 */
    fun label(c: MediaController): String = runCatching {
        val pm = context!!.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString()
    }.getOrDefault(c.packageName)

    /** 結果の source を、スマートフォンではなく端末のアプリにする。 */
    fun tag(result: JSONObject, phoneConnected: Boolean): JSONObject =
        if (active(phoneConnected) != null) result.put("source", "tablet_app") else result

    /** 一覧から選んで再生できないアプリでは、送ったふりをせず断る。 */
    fun checkQueue(c: MediaController) {
        if (c.sessionToken != current?.sessionToken) return
        if ((c.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM == 0L) {
            throw CommandFailure("unsupported", "This music app cannot jump to a queue item. media.next and media.previous work.")
        }
    }
}
