package io.github.muserooms.ui

/**
 * Keeps the music card away while the phone is busy with a call, and after it until music starts
 * again: what "plays" just then is the ringtone, not the owner's music. [clock] is in ms.
 */
internal class MusicHold(private val clock: () -> Long) {
    var held = false
        private set
    /** When the phone was free again, or null while it is busy. */
    private var freeAt: Long? = null

    fun follow(phoneBusy: Boolean) {
        if (phoneBusy) {
            held = true
            freeAt = null
        } else if (held && freeAt == null) {
            freeAt = clock()
        }
    }

    /** Music started playing: a moment after the call it is the owner's music once more. */
    fun onMusicStarted() {
        val free = freeAt ?: return
        if (clock() - free > GRACE_MS) held = false
    }

    companion object {
        /** The ringtone's stream can stop and start again just after the ring; music after this is the owner's. */
        const val GRACE_MS = 3_000L
    }
}
