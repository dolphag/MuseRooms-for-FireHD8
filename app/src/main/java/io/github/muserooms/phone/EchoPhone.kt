package io.github.muserooms.phone

import android.content.Context
import android.util.Log

/**
 * Phone calls on the Echo Show: the set phone's calls ([line]) their sound ([voice]) and how loud it is ([loudness]). Only on
 * an Echo Show with callaudio; elsewhere [install] gives null and MuseRooms only shows who is calling.
 */
internal class EchoPhone private constructor(context: Context) {
    private val voice = CallVoice(::CallAudioSocket, ::EchoSpeaker, { Log.i(TAG, it) })
    val loudness = CallLoudness(context)
    val line = HandsFree(context, ::follow)

    /** The owner talks through the Echo Show now. */
    val talking: Boolean get() = voice.running

    var muted: Boolean
        get() = voice.muted
        set(on) { voice.muted = on }

    /** See [CallVoice.hear]. */
    fun hear(pcm: ByteArray) = voice.hear(pcm)

    /** The call's sound without a call, to check the devices. The next change of a call ends it. */
    fun testSound(on: Boolean) = follow(HandsFreeState(active = on, soundHere = on))

    private fun follow(state: HandsFreeState) {
        Log.i(TAG, "phone: $state")
        if (talksHere(state)) {
            if (voice.running) return
            voice.start()
            loudness.begin()
        } else {
            voice.stop()
            if (!state.ringing && !state.active) loudness.end()
        }
    }

    companion object {
        private const val TAG = "MuseRoomsCall"

        fun install(context: Context): EchoPhone? =
            if (CallAudioSocket.installed()) EchoPhone(context).also { it.line.start() } else null

        /** The sound is here while it rings too (the phone sends its ringtone), but nobody talks before the answer. */
        fun talksHere(state: HandsFreeState) = state.active && state.soundHere
    }
}
