package io.github.muserooms.voice

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 24 kHz to 16 kHz as it comes in: up by 2, a low pass at 7.6 kHz, down by 3. For one thread. */
internal class To16k {
    private val taps = FloatArray(TAPS).also { h ->
        val middle = (TAPS - 1) / 2.0
        for (i in h.indices) {
            val x = i - middle
            val sinc = if (x == 0.0) 2 * CUT else sin(2 * PI * CUT * x) / (PI * x)
            h[i] = (sinc * (0.54 - 0.46 * cos(2 * PI * i / (TAPS - 1)))).toFloat()
        }
        // Of the two samples in the doubled rate one is empty, hence twice the size.
        val sum = h.sum()
        for (i in h.indices) h[i] = h[i] * 2 / sum
    }
    private val past = FloatArray(PAST)
    /** Where the next output lies, in samples of 48 kHz from the start of the next input. */
    private var at = 0

    fun convert(samples: ShortArray, count: Int = samples.size): FloatArray {
        val all = FloatArray(PAST + count)
        past.copyInto(all)
        for (i in 0 until count) all[PAST + i] = samples[i].toFloat()
        val out = FloatArray((2 * count - at + 2) / 3)
        for (n in out.indices) {
            var sum = 0f
            // Only every second tap meets a sample.
            var tap = at and 1
            var i = PAST + (at shr 1)
            while (tap < TAPS) { sum += taps[tap] * all[i]; tap += 2; i-- }
            out[n] = sum
            at += 3
        }
        at -= 2 * count
        all.copyInto(past, 0, all.size - PAST)
        return out
    }

    fun reset() { past.fill(0f); at = 0 }

    private companion object {
        const val TAPS = 63
        const val PAST = 32
        const val CUT = 7_600.0 / 48_000
    }
}
