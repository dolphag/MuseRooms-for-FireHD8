package io.github.muserooms.service

import android.util.Log
import java.io.File

/** The Echo's mic mute switch (amazon-gating), read straight from sysfs where the device has it. */
internal object MicGate {
    private val file = File("/sys/devices/platform/amazon-gating/state")
    private var checkedAt = 0L
    private var last: Boolean? = null

    /** True when muted, false when not, null when this device has no readable switch. */
    fun muted(now: Long): Boolean? {
        if (now - checkedAt < 300L) return last
        checkedAt = now
        val next = runCatching { file.readText().trim() == "1" }.getOrNull()
        if (next != last && last != null) android.util.Log.i("MuseRooms", "Mic switch state now ${if (next == true) "muted" else "on"}")
        last = next
        return last
    }
}
