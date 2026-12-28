package io.github.muserooms.phone

import android.content.Context
import android.util.Log

/**
 * Phone calls on the Echo Show: the set phone's calls ([line]), their sound ([voice]) and how loud
 * it is ([loudness]). Only on an Echo Show with callaudio; elsewhere [install] gives null and
 * MuseRooms only shows who is calling.
 */
internal class EchoPhone private constructor(
    context: Context,
    /** The call or [muted] changed. Comes from other threads. */
    private val onChange: (HandsFreeState, muted: Boolean) -> Unit,
) {
    private val voice = CallVoice(::CallAudioSocket, ::EchoSpeaker, ::noSound, { Log.i(TAG, it) })
    val loudness = CallLoudness(context)
    val line = HandsFree(context, ::follow)
    @Volatile private var state = HandsFreeState()

    /** The owner talks through the Echo Show now. */
    val talking: Boolean get() = voice.running

    var muted: Boolean
        get() = voice.muted
        set(on) {
            voice.muted = on
            onChange(state, on)
        }

    /** See [CallVoice.hear]. */
    fun hear(pcm: ByteArray) = voice.hear(pcm)

    /** The call's sound without a call, to check the devices. The next change of a call ends it. */
    fun testSound(on: Boolean) = follow(state.copy(active = on, soundHere = on))

    private fun follow(now: HandsFreeState) {
        Log.i(TAG, "phone: $now")
        state = now
        if (talksHere(now)) {
            if (!voice.running) {
                voice.start()
                loudness.begin()
            }
        } else {
            voice.stop()
            if (!now.ringing && !now.active) loudness.end()
        }
        onChange(now, voice.muted)
    }

    /** Nobody can talk here: better on the phone than a silent call. */
    private fun noSound() = line.moveToPhone()

    companion object {
        private const val TAG = "MuseRoomsCall"

        fun install(context: Context, onChange: (HandsFreeState, muted: Boolean) -> Unit): EchoPhone? =
            if (CallAudioSocket.installed()) EchoPhone(context, onChange).also { it.line.start() } else null

        /** The sound is here while it rings too (the phone sends its ringtone), but nobody talks before the answer. */
        fun talksHere(state: HandsFreeState) = state.active && state.soundHere
    }
}
