package io.github.muserooms.service

import io.github.muserooms.muse.protocol.SecretSealer
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * A text kept encrypted, as the device's storage is not. [plain] is where an older version kept it in the open:
 * it is read once and goes when the encrypted copy is written. For one thread at a time.
 */
internal class SealedFile(private val file: File, private val plain: File, private val sealer: SecretSealer) {
    /** The text, or null when there is none. Throws when it is there but cannot be read. */
    fun read(): String? {
        if (file.exists()) {
            val text = sealer.open(file.readBytes()).toString(Charsets.UTF_8)
            plain.delete()
            return text
        }
        if (!plain.exists()) return null
        // Should the encrypted copy fail, the next write tries again; the open one stays until then.
        return plain.readText().also { text -> runCatching { write(text) } }
    }

    /** Whole each time, so that a cut-off write leaves the last good copy. */
    fun write(text: String) {
        val next = File(file.path + ".new")
        FileOutputStream(next).use { out ->
            out.write(sealer.seal(text.toByteArray(Charsets.UTF_8)))
            out.fd.sync()
        }
        if (!next.renameTo(file)) throw IOException("not replaced")
        plain.delete()
    }

    fun delete() {
        file.delete()
        plain.delete()
    }
}
