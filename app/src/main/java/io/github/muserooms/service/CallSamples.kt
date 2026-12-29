package io.github.muserooms.service

import android.os.SystemClock
import io.github.muserooms.phone.CallFace

/** Phone calls with made-up people, for screenshots; nobody is called. */
internal object CallSamples {
    private const val TALKED_MS = 83_000L

    /** The face for a preview [mode], or null when it is not one of these. */
    fun face(mode: String, japanese: Boolean): CallFace? {
        val caller = PhoneCaller(names(japanese).first(), number = number(1))
        return when (mode) {
            "phone_ringing" -> CallFace.Ringing(caller, canAnswer = true)
            "phone_calling" -> CallFace.Calling(caller)
            "phone_talking" -> CallFace.Talking(caller, SystemClock.elapsedRealtime() - TALKED_MS, muted = false)
            else -> null
        }
    }

    fun names(japanese: Boolean) =
        if (japanese) listOf("山田 花子", "山田 太郎", "山田 次郎") else listOf("Hanako Yamada", "Taro Yamada", "Jiro Yamada")

    /** Numbers that belong to nobody. */
    fun number(n: Int) = "090-0000-000$n"
}
