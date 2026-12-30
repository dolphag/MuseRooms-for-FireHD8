package io.github.muserooms.service

import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallAsideTest {
    @Test
    fun `the call is held before Muse listens and goes on after the conversation`() = runBlocking {
        val events = mutableListOf<String>()
        var talking = false
        val aside = CallAside(this, { events += if (it) "held" else "goes on" }, { events += "talk"; talking = true; true }, { talking })
        aside.begin()
        aside.begin()
        assertEquals(listOf("held", "talk"), events)
        delay(150)
        assertTrue(aside.on)
        talking = false
        withTimeout(5_000) { while (aside.on) delay(10) }
        assertEquals(listOf("held", "talk", "goes on"), events)
        coroutineContext.cancelChildren()
    }

    @Test
    fun `the call goes on at once when Muse cannot talk`() = runBlocking {
        val held = mutableListOf<Boolean>()
        val aside = CallAside(this, { held += it }, { false }, { false })
        aside.begin()
        assertEquals(listOf(true, false), held)
        assertFalse(aside.on)
    }
}

class PhoneWordsTest {
    @Test
    fun `words that end the phone call`() {
        for (t in listOf("電話切って", "電話を切ってください。", "Hey Muse、電話切って", "切って", "通話終了", "通話を終わらせて", "hang up", "Hang up the phone, please", "End the call"))
            assertTrue(t, PhoneWords.endCall(t))
        for (t in listOf("終わり", "キャンセル", "電話して", "電話を切らないで", "電気切って", "昨日の電話切ってごめんって送って", "明日の予定は？", "大丈夫", "call mom"))
            assertFalse(t, PhoneWords.endCall(t))
    }
}
