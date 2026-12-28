package io.github.muserooms.ui

import io.github.muserooms.R
import io.github.muserooms.phone.CallFace

/** What the owner can do on the call card. */
internal enum class CallAction { ANSWER, DECLINE, MUTE, HANG_UP, TO_PHONE }

/** What the call card shows, whoever calls: the iPhone or Muse. */
internal data class CallLook(
    val icon: Icon,
    val name: String,
    val sub: String,
    val buttons: List<Button> = emptyList(),
    /** The card can be put away while it rings on elsewhere. */
    val closes: Boolean = false,
    /** On a line of its own, under the name; empty when unknown or when it is the name. */
    val number: String = "",
) {
    enum class Icon { RINGING, TALKING, ENDED, MUSE }
    enum class Tone { GREEN, RED, PLAIN, LIT }
    data class Button(val action: CallAction, val icon: Int, val label: Int, val tone: Tone)

    companion object {
        private val DECLINE = Button(CallAction.DECLINE, R.drawable.ic_hangup, R.string.cd_ring_decline, Tone.RED)
        private val ANSWER = Button(CallAction.ANSWER, R.drawable.ic_answer, R.string.cd_ring_accept, Tone.GREEN)
        private val HANG_UP = Button(CallAction.HANG_UP, R.drawable.ic_hangup, R.string.call_end, Tone.RED)
        private val TO_PHONE = Button(CallAction.TO_PHONE, R.drawable.ic_smartphone, R.string.call_to_phone, Tone.PLAIN)
        private fun mute(on: Boolean) =
            Button(CallAction.MUTE, if (on) R.drawable.ic_muted else R.drawable.ic_mic, R.string.call_mute, if (on) Tone.LIT else Tone.PLAIN)

        /** Muse calling the owner. Once answered the buttons go while the conversation connects. */
        fun muse(name: String, sub: String, answered: Boolean) =
            CallLook(Icon.MUSE, name, sub, if (answered) emptyList() else listOf(DECLINE, ANSWER))

        /** The phone's call at [now] on its clock. [micOff]: the Echo Show's own mic switch is off. */
        fun of(face: CallFace, now: Long, micOff: Boolean, text: (id: Int, args: Array<out Any>) -> String): CallLook {
            fun say(id: Int, vararg args: Any) = text(id, args)
            val caller = face.caller
            // The phone's own words for a withheld or unavailable number come as the name.
            val name = caller.name.ifEmpty { caller.number }.ifEmpty { say(R.string.call_unknown) }
            val number = caller.number.takeUnless { caller.name.isEmpty() || sameNumber(it, caller.name) }.orEmpty()
            return when (face) {
                is CallFace.Ringing -> {
                    val from = caller.detail
                    val sub = when {
                        face.canAnswer -> if (from.isEmpty()) say(R.string.ring_here) else say(R.string.ring_here_from, from)
                        from.isEmpty() -> say(R.string.ring_on_iphone)
                        else -> say(R.string.ring_on_iphone_from, from)
                    }
                    CallLook(Icon.RINGING, name, sub,
                        if (face.canAnswer) listOf(DECLINE, ANSWER) else emptyList(), closes = true, number = number)
                }
                is CallFace.Talking -> {
                    val state = if (micOff) R.string.call_mic_off else if (face.muted) R.string.call_muted else R.string.call_talking
                    CallLook(Icon.TALKING, name, say(state, length(now - face.since)),
                        listOf(mute(face.muted), HANG_UP, TO_PHONE), number = number)
                }
                is CallFace.Ended ->
                    CallLook(Icon.ENDED, name, say(R.string.call_ended, length(face.lastedMs)), number = number)
            }
        }

        /** The phone gives an unknown caller's number as the name, written its own way: 090… or +81 90…. */
        private fun sameNumber(a: String, b: String): Boolean {
            fun end(s: String) = s.filter(Char::isDigit).takeLast(9)
            return end(a) == end(b)
        }

        /** 0:42, 12:05, 1:02:03. */
        fun length(ms: Long): String {
            val s = ms.coerceAtLeast(0) / 1000
            return if (s < 3600) "%d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60)
            else "%d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
        }
    }
}
