package io.github.muserooms.service

/**
 * What a silent microphone means. Pure zeros for a while are a switched-off mic, unless another app
 * is recording: Android then hands us zeros too, and the mic is only [taken].
 */
internal class MicSilence(
    /** Whether Android gives our microphone to another app now. Asked only while the mic is silent. */
    private val takenByAnother: () -> Boolean,
) {
    private var zeros = 0

    /** The mic has given only zeros for [MUTE_SAMPLES], with nobody else using it. */
    val muted: Boolean get() = zeros >= MUTE_SAMPLES

    /** Another app has the microphone. */
    var taken = false
        private set

    fun hear(pcm: ByteArray) {
        val silent = pcm.all { it == 0.toByte() }
        // A mic that was off before the other app came stays off.
        taken = silent && !muted && takenByAnother()
        zeros = if (silent && !taken) (zeros + pcm.size / 2).coerceAtMost(MUTE_SAMPLES) else 0
    }

    companion object {
        /** 0.6 s. */
        const val MUTE_SAMPLES = io.github.muserooms.muse.protocol.VoiceCall.SAMPLE_RATE * 600 / 1000
    }
}
