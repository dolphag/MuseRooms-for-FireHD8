package io.github.muserooms.phone

import kotlin.concurrent.thread

/**
 * Lets the owner and the caller talk through the Echo Show, between [start] and [stop]. The rest of
 * the time what the microphone hears is dropped here.
 */
internal class CallVoice(
    private val openPipe: () -> CallPipe,
    private val openSpeaker: () -> CallSpeaker,
    /** The sound could not start, or stopped by itself in the call. */
    private val onLost: () -> Unit = {},
    private val log: (String) -> Unit = {},
) {
    private class Line(val pipe: CallPipe, val speaker: CallSpeaker) { val mic = MicToPhone() }

    @Volatile private var line: Line? = null
    /** The caller does not hear the room. */
    @Volatile var muted = false

    val running: Boolean get() = line != null

    @Synchronized
    fun start() {
        if (line != null) return
        muted = false
        // The pipe first: callaudio must have its sound device before the speaker starts.
        val pipe = try { openPipe() } catch (e: Exception) { log("no call sound: ${e.message}"); onLost(); return }
        val speaker = try { openSpeaker() } catch (e: Exception) { pipe.close(); log("no speaker: ${e.message}"); onLost(); return }
        val mine = Line(pipe, speaker)
        line = mine
        thread(name = "call-voice") { listen(mine) }
        log("call sound on")
    }

    @Synchronized
    fun stop() {
        val old = line ?: return
        line = null
        old.pipe.close()  // ends listen(), which closes the speaker
        log("call sound off")
    }

    /** Each block the microphone hears (24 kHz, 16-bit), from the capture loop. */
    fun hear(pcm: ByteArray) {
        val to = line ?: return
        val samples = to.mic.convert(pcm)
        if (!muted) to.pipe.write(samples)
    }

    private fun listen(mine: Line) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        mine.speaker.use { speaker ->
            while (line === mine) speaker.play(mine.pipe.read() ?: break)
        }
        synchronized(this) {
            if (line !== mine) return  // stopped on purpose
            log("callaudio went away")
            stop()
        }
        onLost()
    }
}
