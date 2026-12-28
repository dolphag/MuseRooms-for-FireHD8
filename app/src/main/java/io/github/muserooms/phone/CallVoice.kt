package io.github.muserooms.phone

import kotlin.concurrent.thread

/** Lets the owner and the caller talk through the Echo Show, between [start] and [stop]. */
internal class CallVoice(
    private val openPipe: () -> CallPipe,
    private val openSpeaker: () -> CallSpeaker,
    private val openMic: () -> CallMic,
    /** The sound could not start, or stopped by itself in the call. */
    private val onLost: () -> Unit = {},
    private val log: (String) -> Unit = {},
) {
    private class Line(val pipe: CallPipe, val speaker: CallSpeaker)

    @Volatile private var line: Line? = null
    /** The caller does not hear the room. */
    @Volatile var muted = false

    val running: Boolean get() = line != null

    @Synchronized
    fun start() {
        if (line != null) return
        muted = false
        val opened = mutableListOf<AutoCloseable>()
        val mine = try {
            // The pipe first: callaudio must have its sound device before the speaker starts.
            val pipe = openPipe().also { opened += it }
            Line(pipe, openSpeaker().also { opened += it })
        } catch (e: Exception) {
            opened.forEach { it.close() }
            log("no call sound: ${e.message}")
            onLost()
            return
        }
        line = mine
        thread(name = "call-voice") { listen(mine) }
        thread(name = "call-mic") { speak(mine) }
        log("call sound on")
    }

    @Synchronized
    fun stop() {
        val old = line ?: return
        line = null
        old.pipe.close()  // ends listen(), which closes the speaker; speak() ends with its next block
        log("call sound off")
    }

    private fun speak(mine: Line) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        val toPhone = MicToPhone()
        val howl = HowlStop { log("to the phone: $it") }
        // Opened here: it may take a moment, and the caller should be heard meanwhile.
        val opened = try { openMic() } catch (e: Exception) { ended(mine, "no microphone: ${e.message}"); return }
        opened.use { mic ->
            while (line === mine) {
                val samples = toPhone.convert(mic.read() ?: break)
                howl.pass(samples)
                if (!muted && line === mine) mine.pipe.write(samples)
            }
        }
        ended(mine, "the microphone stopped")
    }

    private fun listen(mine: Line) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        mine.speaker.use { speaker ->
            val howl = HowlStop { log("from the phone: $it") }
            while (line === mine) {
                val samples = mine.pipe.read() ?: break
                howl.pass(samples)
                speaker.play(samples)
            }
            log(speaker.report)
        }
        ended(mine, "callaudio went away")
    }

    private fun ended(mine: Line, why: String) {
        synchronized(this) {
            if (line !== mine) return  // stopped on purpose, or by the other thread
            log(why)
            stop()
        }
        onLost()
    }
}
