package io.github.muserooms.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Someone says the wake word a number of times in front of the device, or one everyday phrase after another
 * (which must not wake it), led by a card on the screen. While it goes on nothing else listens. Neither
 * [cue] nor [save], which gets each usable phrase, may block.
 */
internal class VoiceEnrollment(
    private val clock: () -> Long,
    private val cue: (Cue) -> Unit,
    private val save: (person: String, pcm: ByteArray) -> Unit,
) {
    /** Moments to give a sound, so nobody has to look at the screen. The microphone is not used while it plays. */
    enum class Cue { BEGIN, TAKEN, DONE }

    enum class Hint { SAY_IT, HEARD, SHORT, LONG, TOO_LOUD }

    /** Where to speak from: the device hears a voice differently across the room. */
    enum class Place { NEAR, ACROSS }

    data class Session(val person: String, val phrases: List<String>, val needed: Int, val done: Int = 0, val hint: Hint = Hint.SAY_IT) {
        /** What to say now: the phrases in turn. Once finished, the last one stays. */
        val phrase get() = phrases[minOf(done, needed - 1) % phrases.size]
        val varied get() = phrases.size > 1
        val place get() = if (done < (needed + 1) / 2) Place.NEAR else Place.ACROSS
        val finished get() = done >= needed
    }

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session
    val active get() = _session.value?.finished == false

    private var cutter = PhraseCutter()
    private var pausedUntil = 0L
    private var lastAt = 0L

    @Synchronized
    fun begin(person: String, phrases: List<String>, needed: Int): Boolean {
        if (active || needed !in 1..MOST || phrases.isEmpty() || phrases.any { it.isBlank() }) return false
        cutter = PhraseCutter()
        lastAt = clock()
        pausedUntil = lastAt + SETTLE_MS
        _session.value = Session(person, phrases, needed)
        cue(Cue.BEGIN)
        return true
    }

    @Synchronized
    fun end() { _session.value = null }

    /** Every frame of the microphone, 24 kHz. */
    @Synchronized
    fun hear(pcm: ByteArray) {
        val s = _session.value?.takeIf { !it.finished } ?: return
        val now = clock()
        if (now - lastAt > IDLE_MS) return end()
        // The device's own sound is not a phrase.
        if (now < pausedUntil) return
        when (val heard = cutter.hear(pcm) ?: return) {
            is PhraseCutter.Heard.Phrase -> {
                save(s.person, heard.pcm)
                lastAt = now
                pausedUntil = now + PAUSE_MS
                val next = s.copy(done = s.done + 1, hint = Hint.HEARD)
                _session.value = next
                cue(if (next.finished) Cue.DONE else Cue.TAKEN)
            }
            is PhraseCutter.Heard.Unusable -> _session.value = s.copy(hint = when (heard.fault) {
                PhraseCutter.Fault.SHORT -> Hint.SHORT
                PhraseCutter.Fault.LONG -> Hint.LONG
                PhraseCutter.Fault.TOO_LOUD -> Hint.TOO_LOUD
            })
        }
    }

    companion object {
        const val MOST = 50
        private const val SETTLE_MS = 1_000L
        private const val PAUSE_MS = 600L
        /** Nobody speaks any more: the microphone goes back to the wake word. */
        private const val IDLE_MS = 90_000L
    }
}
