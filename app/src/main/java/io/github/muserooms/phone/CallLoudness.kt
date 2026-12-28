package io.github.muserooms.phone

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import io.github.muserooms.service.CallVolume

/**
 * How loud the caller is. A call starts as loud as Muse's voice. Android's Bluetooth sets the call volume
 * to what the phone last had, at the ring and again just after the answer, often close to nothing.
 */
internal class CallLoudness(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val settle = Runnable { CallVolume.syncVoice(context) }

    /** From 0 to 1. */
    val level: Float
        get() {
            val least = audio.getStreamMinVolume(STREAM)
            return (audio.getStreamVolume(STREAM) - least + 1f) / (audio.getStreamMaxVolume(STREAM) - least + 1f)
        }

    fun begin() {
        settle.run()
        main.postDelayed(settle, AFTER_PHONE_MS)
    }

    /** A volume key. */
    fun step(up: Boolean) {
        main.removeCallbacks(settle)
        audio.adjustStreamVolume(STREAM, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
    }

    /** The call is over, answered or not: the volume is Muse's again. */
    fun end() {
        main.removeCallbacks(settle)
        settle.run()
    }

    private companion object {
        const val STREAM = AudioManager.STREAM_VOICE_CALL
        /** The phone's own volume came 0.3 s after the answer. */
        const val AFTER_PHONE_MS = 1_000L
    }
}
