package io.github.ttsuru.echomuse.service

import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import io.github.ttsuru.muse.audio.AndroidMic24kCapture
import io.github.ttsuru.muse.protocol.VoiceCall
import io.github.ttsuru.muse.wakeword.PreRollFrameBuffer
import io.github.ttsuru.muse.wakeword.WakeWordBacklogException
import io.github.ttsuru.muse.wakeword.WakeWordDetector
import java.util.concurrent.atomic.AtomicLong

/** Each detector reset also invalidates any detection still waiting to start a call. */
internal class WakeCallGuard {
    private val revision = AtomicLong()
    val generation get() = revision.get()
    fun reset() { revision.incrementAndGet() }

    // Both registration and the decision to hang up run under the service's call lock.
    private var wakeCall: Long? = null

    fun register(call: Long, detection: Long?, enabled: Boolean): Boolean {
        if (detection != null && (!enabled || detection != generation)) return false
        wakeCall = if (detection != null) call else null
        return true
    }

    fun disable(activeCall: Long): Long? {
        reset()
        return wakeCall?.takeIf { it == activeCall }
    }
}

internal class AudioCaptureLoop(
    private val scope: CoroutineScope,
    private val _state: MutableStateFlow<EchoMuseUiState>,
    private val preRollBuffer: PreRollFrameBuffer,
    private val wakeCalls: WakeCallGuard,
    private val isCallActive: () -> Boolean,
    private val canListen: () -> Boolean,
    private val onWake: (Long) -> Unit,
    /** Each frame handed to a call, so the call input can read it at once. */
    private val onFrame: () -> Unit,
    private val onOverflow: () -> Unit,
) {
    private var audioLoopJob: Job? = null

    private companion object {
        const val TAG = "EchoMuse"

        /** RMS of 16-bit little-endian PCM, for the once-a-minute mic log. */
        fun rms(pcm: ByteArray): Int {
            val n = pcm.size / 2
            if (n == 0) return 0
            var sum = 0.0
            for (i in 0 until n) {
                val v = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF)).toShort().toDouble()
                sum += v * v
            }
            return kotlin.math.sqrt(sum / n).toInt()
        }
    }

    fun restartAudioLoop() {
        val prev = audioLoopJob
        audioLoopJob = null
        ensureAudioLoop(waitForPrevious = prev)
    }

    fun ensureAudioLoop(waitForPrevious: Job? = null) {
        if (audioLoopJob?.isActive == true) return
        audioLoopJob = scope.launch {
            if (waitForPrevious != null) {
                try {
                    waitForPrevious.cancelAndJoin()
                } catch (_: Exception) {
                }
            }
            while (isActive) {
                if (!_state.value.hasMicPermission) {
                    _state.update { it.copy(wakeListeningActive = false) }
                    delay(2000L)
                    continue
                }
                var record: AndroidMic24kCapture? = null
                var detector: WakeWordDetector? = null
                try {
                    val sensitivity = _state.value.wakeSensitivity
                    detector = WakeWordDetector(sensitivity)
                    record = AndroidMic24kCapture()

                    val frameShorts = ShortArray(VoiceCall.FRAME_SAMPLES)
                    var silentSamples = 0
                    val muteSamples = VoiceCall.SAMPLE_RATE * 600 / 1000
                    var micLogAt = 0L
                    var detectorGeneration = wakeCalls.generation

                    while (isActive && _state.value.hasMicPermission) {
                        val generation = wakeCalls.generation
                        val pcmBytes = record.nextFrame()
                        val nowElapsed = SystemClock.elapsedRealtime()
                        val wasSilent = silentSamples >= muteSamples
                        silentSamples = if (pcmBytes.all { it == 0.toByte() }) {
                            (silentSamples + pcmBytes.size / 2).coerceAtMost(muteSamples)
                        } else 0
                        val silent = silentSamples >= muteSamples
                        val gate = MicGate.muted(nowElapsed)
                        if (silent && !wasSilent) Log.i(TAG, "Mic went silent (gate=$gate)")
                        if (!silent && wasSilent) Log.i(TAG, "Mic has sound again (gate=$gate)")
                        if (nowElapsed - micLogAt > 60_000L) {
                            micLogAt = nowElapsed
                            Log.i(TAG, "Mic level rms=${rms(pcmBytes)} silent=$silent gate=$gate")
                        }
                        // Only a long press really switches the mic. A short press while muted turns the
                        // light (and the switch's state file) off but leaves the mic cut, so it counts as
                        // muted when either the switch says so or the samples are pure zero (0.6 s).
                        val hwMuted = gate == true || silent
                        val muteQuiet = hwMuted && gate == false

                        val callActive = isCallActive()
                        if (callActive) {
                            try {
                                preRollBuffer.pushFrame(pcmBytes, nowElapsed)
                                onFrame()
                            } catch (_: WakeWordBacklogException) {
                                onOverflow()
                                continue
                            }
                        }

                        if (detectorGeneration != generation) {
                            detector.reset()
                            detectorGeneration = generation
                        }

                        val inCooldown = nowElapsed < _state.value.postHangupGuardUntilElapsedMs
                        val curState = _state.value
                        val shouldDetect = !callActive && canListen() &&
                            !inCooldown &&
                            curState.wakeWordEnabled &&
                            curState.suspendedVmId == null &&
                            curState.isPaired &&
                            curState.effectiveStage == ScreenStage.STANDBY &&
                            !(curState.resting && !curState.restListens) &&
                            !hwMuted

                        var woke = false
                        if (shouldDetect) {
                            val readTotal = pcmBytes.size / 2
                            ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
                                .asShortBuffer().get(frameShorts, 0, readTotal)
                            woke = detector.feed(frameShorts, readTotal)
                        }

                        val cur = _state.value
                        if (woke || cur.wakeListeningActive != shouldDetect || cur.hardwareMicMuted != hwMuted ||
                            cur.micMuteQuiet != muteQuiet) {
                            val score = if (woke) detector.takePeakScore() else 0f
                            _state.update { s ->
                                s.copy(
                                    wakeListeningActive = shouldDetect,
                                    hardwareMicMuted = hwMuted,
                                    micMuteQuiet = muteQuiet,
                                    lastWakeScore = if (score > 0f) score else s.lastWakeScore,
                                )
                            }
                        }

                        if (woke && !isCallActive()) {
                            detector.reset()
                            onWake(generation)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("EchoMuse", "Audio capture loop restarting after error: ${e.message}")
                    _state.update { it.copy(wakeListeningActive = false) }
                    delay(1500L)
                } finally {
                    try {
                        record?.close()
                    } catch (_: Exception) {
                    }
                    try {
                        detector?.close()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
}
