package io.github.muserooms.service

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceOutputTest {
    @Test
    fun aPhoneUsesItsSpeakerNotItsEarpiece() {
        assertEquals(AudioAttributes.USAGE_ASSISTANT,
            VoiceOutput.usageFor(listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
    }

    @Test
    fun anEchoShowKeepsMuseApartFromTheMusic() {
        assertEquals(AudioAttributes.USAGE_VOICE_COMMUNICATION, VoiceOutput.usageFor(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
    }
}
