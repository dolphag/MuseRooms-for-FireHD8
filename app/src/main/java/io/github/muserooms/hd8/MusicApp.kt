package io.github.muserooms.hd8

import android.content.Context
import android.content.Intent
import io.github.muserooms.muse.protocol.Command
import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.service.DeviceProfile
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
