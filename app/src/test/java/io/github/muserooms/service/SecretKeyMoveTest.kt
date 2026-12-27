package io.github.muserooms.service

import io.github.muserooms.muse.protocol.SecretSealer
import java.io.File
import java.nio.file.Files
import java.util.Base64
import javax.crypto.AEADBadTagException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretKeyMoveTest {
    /** Stands in for a Keystore key: only the same key opens what it sealed. */
    private class FakeKey(private val id: Byte, var failOpen: Exception? = null) : SecretSealer {
        override fun seal(plain: ByteArray) = byteArrayOf(id) + plain
        override fun open(sealed: ByteArray): ByteArray {
            failOpen?.let { throw it }
            if (sealed.isEmpty() || sealed[0] != id) throw AEADBadTagException("another key")
            return sealed.copyOfRange(1, sealed.size)
        }
    }

    private val dir: File = Files.createTempDirectory("secret-move").toFile()
    private val old = FakeKey(1)
    private val new = FakeKey(2)

    @After fun cleanUp() { dir.deleteRecursively() }

    private fun write(name: String, key: SecretSealer, text: String) =
        File(dir, name).writeText(SecretKeyMove.SEALED_PREFIX + Base64.getEncoder().encodeToString(key.seal(text.toByteArray())))

    private fun read(name: String, key: SecretSealer): String {
        val raw = File(dir, name).readText()
        return String(key.open(Base64.getDecoder().decode(raw.removePrefix(SecretKeyMove.SEALED_PREFIX))))
    }

    @Test fun secretsMoveToTheNewKey() {
        write("sdk_token", old, "token")
        write("pairing.json", old, "{\"pairingId\":\"p\"}")
        assertTrue(SecretKeyMove.move(dir, old, new))
        assertEquals("token", read("sdk_token", new))
        assertEquals("{\"pairingId\":\"p\"}", read("pairing.json", new))
        assertTrue(dir.listFiles()!!.none { it.name.startsWith(".") })
    }

    @Test fun secretsAlreadyOnTheNewKeyStay() {
        write("sdk_token", new, "token")
        val before = File(dir, "sdk_token").readText()
        assertTrue(SecretKeyMove.move(dir, old, new))
        assertEquals(before, File(dir, "sdk_token").readText())
    }

    @Test fun nothingToMove() {
        assertTrue(SecretKeyMove.move(dir, old, new))
    }

    @Test fun plainFilesAreLeftToTheStore() {
        File(dir, "sdk_token").writeText("plain")
        assertTrue(SecretKeyMove.move(dir, old, new))
        assertEquals("plain", File(dir, "sdk_token").readText())
    }

    @Test fun aPassingFailureKeepsTheOldKey() {
        write("sdk_token", old, "token")
        old.failOpen = IllegalStateException("keystore busy")
        assertFalse(SecretKeyMove.move(dir, old, new))
        old.failOpen = null
        assertEquals("token", read("sdk_token", old))
        // The next start moves it.
        assertTrue(SecretKeyMove.move(dir, old, new))
        assertEquals("token", read("sdk_token", new))
    }

    @Test fun aSecretNoKeyOpensDoesNotHoldTheMoveBack() {
        write("sdk_token", FakeKey(9), "lost")
        write("pairing.json", old, "{}")
        assertTrue(SecretKeyMove.move(dir, old, new))
        assertEquals("{}", read("pairing.json", new))
    }
}
