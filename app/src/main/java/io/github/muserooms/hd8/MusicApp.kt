package io.github.muserooms.hd8

import android.content.Context
import android.content.Intent
import io.github.muserooms.muse.protocol.Command
import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.service.DeviceProfile
import io.github.muserooms.service.EndWords
import io.github.muserooms.service.QuickMusic
import org.json.JSONObject

/** 端末の音楽アプリの画面を開く、Muse 向けの命令。Echo Show には出さない。 */
internal object MusicApp {
    const val OPEN = "display.open_music_app"
    private const val SPOTIFY = "com.spotify.music"

    fun commands(guard: () -> Unit, context: () -> Context?): List<Command> =
        if (DeviceProfile.current.isEchoShow) emptyList() else listOf(
            Command(
                name = OPEN,
                description = "Open the tablet's music app (Spotify) on the screen. Use this when someone asks to open or launch Spotify, " +
                    "or when music cannot play here because no player is active: open it, then play. \"Hey Muse\" brings your room back.",
            ) {
                guard()
                open(context() ?: throw CommandFailure("unavailable", "The device is not ready yet. Try again shortly."))
            },
        )

    private fun words(vararg w: String) = w.map { EndWords.normalise(it) }.sortedByDescending { it.length }
    private val names = words("Spotify", "スポティファイ", "スポティファイー", "スポーティファイ")
    private val opens = words("開いて", "ひらいて", "開く", "起動", "立ち上げて", "たちあげて", "表示", "見せて", "出して", "open", "launch")
    private val fillers = words("アプリ", "画面", "ください", "お願いします", "お願い", "ちょうだい", "して", "app", "the", "please",
        "を", "の", "は", "ね", "よ")

    /**
     * 「Spotifyを開いて」だけの言葉か。Muse は「開いて」を「再生して」と受け取ることがあるので、端末で読み取って開く。
     * 曲名などが付いていれば false で、いつもどおり Muse が答える。
     */
    fun asksToOpen(said: String): Boolean {
        var rest = QuickMusic.stripWake(EndWords.normalise(said))
        fun take(words: List<String>): Boolean {
            val w = words.firstOrNull { it in rest } ?: return false
            rest = rest.replaceFirst(w, " ")
            return true
        }
        if (!take(names) || !take(opens)) return false
        while (take(fillers)) Unit
        return rest.isBlank()
    }

    /** 端末で読み取れたら、会話を [close] で閉じて開く。開けないときは Muse に任せる。 */
    fun openIfAsked(said: String, ctx: Context?, close: () -> Unit): Boolean {
        if (ctx == null || DeviceProfile.current.isEchoShow || !asksToOpen(said)) return false
        if (runCatching { open(ctx) }.isFailure) return false
        close()
        return true
    }

    private fun open(ctx: Context): JSONObject {
        val pkg = TabletMusic.current?.packageName ?: SPOTIFY
        val launch = ctx.packageManager.getLaunchIntentForPackage(pkg)
            ?: ctx.packageManager.getLaunchIntentForPackage(SPOTIFY)
            ?: throw CommandFailure("unavailable", "Spotify is not installed on this tablet")
        try {
            ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            throw CommandFailure("unavailable", "The music app could not be opened")
        }
        return JSONObject().put("result", "opened")
    }
}
