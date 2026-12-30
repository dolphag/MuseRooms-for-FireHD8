package io.github.muserooms.voice

import io.github.muserooms.muse.protocol.SecretSealer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceSamplesTest {
    @get:Rule val folder = TemporaryFolder()
    private val sealer = object : SecretSealer {
        override fun seal(plain: ByteArray) = plain.reversedArray()
        override fun open(sealed: ByteArray) = sealed.reversedArray()
    }

    @Test fun keepsPeopleApartAndDeletesOne() {
        val samples = VoiceSamples(folder.root, sealer)
        repeat(11) { samples.add("owner", byteArrayOf(it.toByte(), 0)) }
        samples.add("other1", byteArrayOf(9, 9))
        assertEquals(listOf("other1", "owner"), samples.people())
        assertEquals((0..10).toList(), samples.read("owner").map { it[44].toInt() })
        assertArrayEquals(VoiceSamples.wav(byteArrayOf(9, 9)), samples.read("other1").single())
        samples.delete("owner")
        assertEquals(0, samples.count("owner"))
        assertEquals(1, samples.count("other1"))
    }

    @Test fun aNameIsNeverAPath() {
        assertThrows(IllegalArgumentException::class.java) { VoiceSamples(folder.root, sealer).add("../x", byteArrayOf(0, 0)) }
    }
}
