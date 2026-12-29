package io.github.muserooms.voice

import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What was said in the last 775 ms, as 96 numbers. */
internal interface Embedding : Closeable {
    /** [OwnVoiceDetector.SEEN] frames of [MelBands.BANDS]. */
    fun of(mels: FloatArray): FloatArray
}

/** Google's speech_embedding model (Apache License 2.0), about 20 ms a time on an Echo Show 5. For one thread. */
internal class SpeechEmbedding(model: ByteArray) : Embedding {
    private val input = floats(OwnVoiceDetector.SEEN * MelBands.BANDS)
    private val output = floats(WakeModel.SIZE)
    private val net = Interpreter(
        ByteBuffer.allocateDirect(model.size).order(ByteOrder.nativeOrder()).put(model).apply { rewind() },
        // More than twice as fast as without it, on the one thread it gets.
        Interpreter.Options().setNumThreads(1).setUseXNNPACK(true),
    ).apply {
        resizeInput(0, intArrayOf(1, OwnVoiceDetector.SEEN, MelBands.BANDS, 1))
        allocateTensors()
    }

    override fun of(mels: FloatArray): FloatArray {
        input.rewind(); input.asFloatBuffer().put(mels)
        output.rewind()
        net.run(input, output)
        output.rewind()
        return FloatArray(WakeModel.SIZE).also { output.asFloatBuffer().get(it) }
    }

    override fun close() = net.close()

    private fun floats(count: Int) = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
}
