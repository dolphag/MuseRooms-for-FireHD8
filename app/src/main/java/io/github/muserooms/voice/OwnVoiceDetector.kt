package io.github.muserooms.voice

/** Hears [model]'s phrase from its owner in 24 kHz sound, and nothing from anyone else. For one thread. */
internal class OwnVoiceDetector(
    private val model: WakeModel,
    level: WakeModel.Level,
    private val embedding: Embedding,
) : WakeEar {
    private val threshold = model.threshold(level)
    private val to16k = To16k()
    private val bands = MelBands()
    private val piece = FloatArray(MelBands.PIECE)
    private val mels = FloatArray(SEEN * MelBands.BANDS)
    private val features = FloatArray(WakeModel.STEPS * WakeModel.SIZE)
    private val waiting = FloatArray(MelBands.STEP)
    private var filled = 0
    private var steps = 0
    private var high = 0
    private var quietSteps = 0
    private var best = 0f

    override fun reset() {
        to16k.reset()
        filled = 0; steps = 0; high = 0; quietSteps = 0; best = 0f
    }

    override fun feed(pcm24k: ShortArray, frames: Int): Boolean {
        var woke = false
        for (sample in to16k.convert(pcm24k, frames)) {
            waiting[filled++] = sample
            if (filled == waiting.size) { filled = 0; if (step()) woke = true }
        }
        return woke
    }

    override fun takePeakScore(): Float = best.also { best = 0f }

    override fun close() = embedding.close()

    private fun step(): Boolean {
        piece.copyInto(piece, 0, MelBands.STEP)
        waiting.copyInto(piece, MelBands.PIECE - MelBands.STEP)
        push(mels, bands.of(piece))
        steps++
        // What it was trained on was never half empty: no answer until everything is real sound.
        if (steps <= WARM) return false
        push(features, embedding.of(mels))
        if (steps < WARM + WakeModel.STEPS) return false
        val score = model.score(features)
        best = maxOf(best, score)
        high = if (score >= threshold) high + 1 else 0
        if (quietSteps > 0) { quietSteps--; return false }
        if (high < model.inARow) return false
        quietSteps = QUIET_STEPS
        return true
    }

    /** [new] goes in at the end, as much falls out at the start. */
    private fun push(all: FloatArray, new: FloatArray) {
        all.copyInto(all, 0, new.size)
        new.copyInto(all, all.size - new.size)
    }

    companion object {
        /** Frames in one picture for the [Embedding]. */
        const val SEEN = 76
        /** Steps of 80 ms before the first full picture. */
        private const val WARM = 9
        /** 2 s before it can wake again. */
        private const val QUIET_STEPS = 25
    }
}
