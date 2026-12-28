package io.github.muserooms.service

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.util.Log
import org.json.JSONObject

/** The Echo Show's music stream and the phone's player, for [PhoneQuiet]. */
internal class PhoneQuietSpeaker(context: Context, private val prefs: SharedPreferences) : PhoneQuiet.Speaker {
    private val audio = context.getSystemService(AudioManager::class.java)

    override var muted: Boolean
        get() = prefs.getBoolean(KEY, false)
        set(on) {
            prefs.edit().putBoolean(KEY, on).apply()
            CallVolume.mutedForPhone = on
            Log.i(TAG, if (on) "phone busy; music off" else "phone free; music back")
            runCatching {
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
            }
        }

    override fun pauseMusic() {
        if (BluetoothMusic.state.value.playback == "playing") runCatching { BluetoothMusic.execute("media.pause", JSONObject()) }
    }

    private companion object {
        const val TAG = "MuseRoomsPhoneQuiet"
        const val KEY = "ring_muted"
    }
}
