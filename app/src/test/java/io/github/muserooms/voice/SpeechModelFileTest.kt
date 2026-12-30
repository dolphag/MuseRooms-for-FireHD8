package io.github.muserooms.voice

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.io.IOException

class SpeechModelFileTest {
    private val dir = File.createTempFile("speech", "").also { it.delete(); it.mkdirs() }
    private val file = File(dir, "model")
    private val good = "abc".toByteArray()
    private val sum = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private var fetched = 0
    private fun model(answer: ByteArray = good) = SpeechModelFile(file, sum) { _, _ -> fetched++; answer }

    @After fun clean() { dir.deleteRecursively() }

    @Test fun isFetchedOnce() {
        assertNull(model().read())
        model().ensure(); model().ensure()
        assertEquals(1, fetched)
        assertArrayEquals(good, model().read())
    }

    @Test fun anotherFileIsNotKept() {
        assertThrows(IOException::class.java) { model("abd".toByteArray()).ensure() }
        assertEquals(0, dir.list()!!.size)
    }

    @Test fun aChangedFileIsNotUsedAndIsFetchedAgain() {
        file.writeText("changed")
        assertNull(model().read())
        model().ensure()
        assertArrayEquals(good, model().read())
    }
}
