package io.github.muserooms.service

import io.github.muserooms.muse.protocol.GadgetStateStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenOwnerTest {
    private val old = "test_token_aaaaaaaaaaaaaaaa"
    private val other = "test_token_bbbbbbbbbbbbbbbb"
    private val hint = GadgetStateStore.sdkTokenHint(old)

    @Test fun anotherTokenUnpairs() {
        assertTrue(EchoMuseRuntime.tokenChangesOwner(hint, "zzzz" + other))
    }

    @Test fun theSameTokenKeepsThePairing() {
        assertFalse(EchoMuseRuntime.tokenChangesOwner(hint, old))
        assertFalse(EchoMuseRuntime.tokenChangesOwner(hint, "  $old\n"))
    }

    @Test fun anUnknownHintKeepsThePairing() {
        assertFalse(EchoMuseRuntime.tokenChangesOwner("none", other))
        assertFalse(EchoMuseRuntime.tokenChangesOwner("", other))
    }
}
