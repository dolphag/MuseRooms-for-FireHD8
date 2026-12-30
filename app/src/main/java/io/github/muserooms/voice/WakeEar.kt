package io.github.muserooms.voice

import io.github.muserooms.muse.wakeword.WakeDetector
import io.github.muserooms.muse.wakeword.WakeWordDetector
import java.io.Closeable

/** What listens for the wake word all day: Meta's "Hey Muse" from anyone, or the owner's own word from the owner. */
internal interface WakeEar : WakeDetector, Closeable {
    /** The best score since the last time this was asked, 0 to 1. */
    fun takePeakScore(): Float
}

internal class HeyMuseEar(private val detector: WakeWordDetector) : WakeEar, WakeDetector by detector {
    override fun takePeakScore() = detector.takePeakScore()
    override fun close() = detector.close()
}
