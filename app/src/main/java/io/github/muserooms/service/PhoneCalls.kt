package io.github.muserooms.service

import io.github.muserooms.phone.HandsFreeState

/** Who is calling, as the phone shows it. */
data class PhoneCaller(
    /** Empty when the phone gives no name. */
    val name: String,
    /** What the phone shows under the name, such as the number's area or "mobile"; may be empty. */
    val detail: String = "",
    /** As written for reading; empty where only the notification tells of the call, or when withheld. */
    val number: String = "",
)

/** The set phone's calls at one moment. */
data class PhoneCalls(
    /** The call that rings now, or null. */
    val ringing: PhoneCaller? = null,
    /** A call is going on: answered, or made from the phone. */
    val talking: Boolean = false,
    /** The owner made a call and waits for the other end to pick up. */
    val dialing: Boolean = false,
) {
    /** The owner is busy with the phone. */
    val busy: Boolean get() = ringing != null || talking || dialing

    /** Together with what the hands-free connection tells, for a phone that does not share its notifications. */
    internal fun with(line: HandsFreeState) = PhoneCalls(
        ringing = ringing ?: if (line.ringing) PhoneCaller("") else null,
        talking = talking || line.active,
        dialing = line.dialing,
    )
}

/**
 * Keeps the phone's calls by notification id and tells [onChange] when what they add up to changes.
 * Pure; not thread-safe.
 */
internal class PhoneCallList(private val onChange: (PhoneCalls) -> Unit) {
    /** Oldest first. */
    private val ringing = LinkedHashMap<Int, PhoneCaller>()
    private val talking = HashSet<Int>()

    var now = PhoneCalls()
        private set

    fun rings(id: Int, caller: PhoneCaller) {
        ringing.remove(id)
        ringing[id] = caller
        update()
    }

    fun talks(id: Int) {
        talking += id
        update()
    }

    fun ended(id: Int) {
        ringing.remove(id)
        talking.remove(id)
        update()
    }

    fun clear() {
        ringing.clear()
        talking.clear()
        update()
    }

    /** With several calls ringing, the newest is the one to show. */
    private fun update() {
        val next = PhoneCalls(ringing.values.lastOrNull(), talking.isNotEmpty())
        if (next == now) return
        now = next
        onChange(next)
    }
}
