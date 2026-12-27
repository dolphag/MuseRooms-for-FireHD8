package io.github.muserooms.service

import io.github.muserooms.muse.protocol.CommandFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserControlsTest {
    @Test fun pageAnswerIsUnquoted() {
        // evaluateJavascript hands back the JSON string as a JSON string literal.
        val o = BrowserControls.parse("\"{\\\"url\\\":\\\"https://muse.ai/\\\",\\\"items\\\":[]}\"")
        assertEquals("https://muse.ai/", o.getString("url"))
    }

    @Test(expected = CommandFailure::class) fun closedBrowser() {
        BrowserControls.parse(null)
    }

    @Test(expected = CommandFailure::class) fun noAnswer() {
        BrowserControls.parse("null")
    }

    @Test fun typedTextCannotBreakOutOfTheScript() {
        val js = BrowserControls.typeScript(3, "a'\"); alert(1); (\"", submit = false)
        assertTrue(js.contains(BrowserControls.jsString("a'\"); alert(1); (\"")))
        assertTrue(js.contains("'password'"))
        assertTrue(js.contains("data-em-id=\"3\""))
        assertTrue(js.contains("if(false)"))
    }

    @Test fun scrollDirections() {
        assertTrue(BrowserControls.scrollScript("down").contains("scrollBy(0,innerHeight*0.8)"))
        assertTrue(BrowserControls.scrollScript("top").contains("scrollTo(0,0)"))
        assertFalse(runCatching { BrowserControls.scrollScript("left") }.isSuccess)
    }

    @Test fun readTakesTheAskedPart() {
        val js = BrowserControls.readScript(100, 500)
        assertTrue(js.contains("text.slice(100,100+500)"))
        assertTrue(js.contains("type!=='password'"))
    }

    @Test fun museTakesTheBrowserWhenItActs() {
        BrowserControls.reset()
        assertEquals(BrowserControls.Control.PERSON, BrowserControls.control.value)
        BrowserControls.museActs(now = 1_000L)
        assertEquals(BrowserControls.Control.MUSE, BrowserControls.control.value)
        // Idle for a while: the person may use it again.
        BrowserControls.checkIdle(now = 1_000L + BrowserControls.MUSE_IDLE_MS - 1)
        assertEquals(BrowserControls.Control.MUSE, BrowserControls.control.value)
        BrowserControls.checkIdle(now = 1_000L + BrowserControls.MUSE_IDLE_MS)
        assertEquals(BrowserControls.Control.PERSON, BrowserControls.control.value)
    }

    @Test fun takingOverRefusesMuseUntilHandedBack() {
        BrowserControls.reset()
        BrowserControls.museActs(now = 1L)
        BrowserControls.takeOver()
        assertEquals(BrowserControls.Control.PERSON, BrowserControls.control.value)
        val refused = runCatching { BrowserControls.museActs(now = 2L) }.exceptionOrNull() as? CommandFailure
        assertEquals("person_in_control", refused?.code)
        BrowserControls.handToMuse(now = 3L)
        assertEquals(BrowserControls.Control.MUSE, BrowserControls.control.value)
        BrowserControls.museActs(now = 4L)
        BrowserControls.reset()
        assertFalse(BrowserControls.personHolds)
    }

    @Test fun badArgumentsAreTheCallersMistake() {
        BrowserControls.reset()
        for ((name, params) in listOf("click" to "{}", "click" to """{"id":"x"}""", "type" to """{"id":1}""", "scroll" to "{}")) {
            try {
                kotlinx.coroutines.runBlocking { BrowserControls.perform(name, org.json.JSONObject(params)) }
                org.junit.Assert.fail("accepted $name $params")
            } catch (e: CommandFailure) {
                assertEquals("$name $params", "invalid_params", e.code)
            }
        }
    }
}
