package io.github.muserooms.phone

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/** The sound of a phone call: 8 kHz, 1 channel. Each converter keeps its place between blocks. */
internal object CallSound {
    const val RATE = 8_000
    const val SPEAKER_RATE = 48_000
    const val MIC_RATE = 24_000
}

/** The weights of a low-pass filter that lets through what is below [cutoff] Hz at [rate]. */
private fun lowPass(cutoff: Double, rate: Int, taps: Int): DoubleArray {
    val weights = DoubleArray(taps) { i ->
        val x = i - (taps - 1) / 2.0
        val f = cutoff / rate
        val sinc = if (x == 0.0) 2 * f else sin(2 * PI * f * x) / (PI * x)
        sinc * (0.54 - 0.46 * cos(2 * PI * i / (taps - 1)))
    }
    val sum = weights.sum()
    return DoubleArray(taps) { weights[it] / sum }
}

/** The last [size] samples. Each is kept twice, so that they always lie in one piece. */
private class Recent(private val size: Int) {
    private val kept = DoubleArray(size * 2)
    private var newest = 0

    fun push(sample: Double) {
        newest = if (newest == 0) size - 1 else newest - 1
        kept[newest] = sample
        kept[newest + size] = sample
    }

    /** These samples, newest first, weighed by every [step]th of [weights] from [first]. */
    fun weigh(weights: DoubleArray, first: Int = 0, step: Int = 1): Double {
        var sum = 0.0
        var w = first
        for (i in newest until newest + size) {
            sum += weights[w] * kept[i]
            w += step
        }
        return sum
    }
}

/** The app's microphone (24 kHz, 16-bit little-endian) as the caller hears it, [gain] times as loud. */
internal class MicToPhone(private val gain: Double = 2.0) {
    private val recent = Recent(WEIGHTS.size)
    private var steady = 0.0
    private var phase = 0

    fun convert(pcm: ByteArray): ShortArray {
        val out = ShortArray((phase + pcm.size / 2) / STEP)
        var n = 0
        for (i in 0 until pcm.size / 2) {
            val sample = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF)).toDouble()
            steady += (sample - steady) * 0.0013  // what does not move is not sound
            recent.push(sample - steady)
            if (++phase < STEP) continue
            phase = 0
            // Rounds off loud sound instead of cutting it.
            out[n++] = (LOUDEST * tanh(recent.weigh(WEIGHTS) * gain / LOUDEST)).toInt().toShort()
        }
        return out
    }

    private companion object {
        const val STEP = CallSound.MIC_RATE / CallSound.RATE
        const val LOUDEST = 30_000.0
        /** Flat up to 3.4 kHz, the top of a phone call, and almost nothing from 4.3 kHz. */
        val WEIGHTS = lowPass(3_700.0, CallSound.MIC_RATE, 192)
    }
}

/** The caller's sound at the speaker's own rate, 48 kHz. */
internal class PhoneToSpeaker {
    private val recent = Recent(WEIGHTS.size / STEP)

    fun convert(samples: ShortArray): ShortArray {
        val out = ShortArray(samples.size * STEP)
        for (i in samples.indices) {
            recent.push(samples[i].toDouble() * STEP)
            // Between two samples there would be zeros: their weights are left out.
            for (part in 0 until STEP) {
                out[i * STEP + part] = recent.weigh(WEIGHTS, part, STEP).toInt().coerceIn(-32_768, 32_767).toShort()
            }
        }
        return out
    }

    private companion object {
        const val STEP = CallSound.SPEAKER_RATE / CallSound.RATE
        /** Flat up to 3.4 kHz too: without the top of the voice the caller sounds muffled. */
        val WEIGHTS = lowPass(3_750.0, CallSound.SPEAKER_RATE, 288)
    }
}
