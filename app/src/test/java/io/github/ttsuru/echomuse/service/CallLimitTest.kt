package io.github.ttsuru.echomuse.service

import org.junit.Assert.assertEquals
import org.junit.Test

class CallLimitTest {
    @Test fun aCallMayRunHalfAnHour() {
        assertEquals(30 * 60.0, EchoMuseRuntime.CALL_LIMIT_SEC, 0.0)
    }
}
