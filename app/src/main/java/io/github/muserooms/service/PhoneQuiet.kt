package io.github.muserooms.service

/**
 * No music while the owner is busy with the phone: the phone's own music is paused, and the Echo Show
 * plays nothing as music, not even the ringtone the iPhone sends over Bluetooth audio.
 *
 * An answered call is a new notification a moment after the ring's one goes, so the music comes back
 * only when the phone has been free for [RELEASE_MS].
 */
internal class PhoneQuiet(
    private val speaker: Speaker,
    /** Runs a step after a delay: a Handler on the device, a clock in tests. */
    private val later: (Long, () -> Unit) -> Unit,
) {
    interface Speaker {
        /** Whether the music is muted for the phone, kept over a restart. */
        var muted: Boolean
        fun pauseMusic()
    }

    private var busy = false
    /** Raised by each change, so a release scheduled before it does nothing. */
    private var change = 0

    /** The app started: a restart during a call must not leave the music muted. */
    fun recover() {
        if (speaker.muted) speaker.muted = false
    }

    fun follow(busyNow: Boolean) {
        if (busyNow == busy) return
        busy = busyNow
        val mine = ++change
        if (!busyNow) {
            later(RELEASE_MS) { if (mine == change) speaker.muted = false }
        } else if (!speaker.muted) {
            speaker.pauseMusic()
            speaker.muted = true
        }
    }

    companion object {
        const val RELEASE_MS = 2_000L
    }
}
