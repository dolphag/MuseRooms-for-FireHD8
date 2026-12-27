package io.github.ttsuru.echomuse.service

import io.github.ttsuru.muse.protocol.CommandFailure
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
}
