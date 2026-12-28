package io.github.muserooms.service

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock

/** Whether Android silences a recording so that another app can use the microphone. */
internal class MicSharing(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var checkedAt = -CHECK_MS
    private var last = false

    fun taken(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - checkedAt < CHECK_MS) return last
        checkedAt = now
        last = runCatching { audio.activeRecordingConfigurations.any { it.isClientSilenced } }.getOrDefault(false)
        return last
    }

    private companion object {
        /** Shorter than the silence that counts as muted, so a stale answer cannot look like one. */
        const val CHECK_MS = 300L
    }
}
