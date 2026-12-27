package io.github.ttsuru.echomuse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmbeddedTokenTest {
    private val token = "mgst_" + "a".repeat(42) + "A"
    private val other = "mgst_" + "b".repeat(42) + "A"

    @Test fun anAppBuiltWithoutATokenSavesNothing() {
        assertNull(EmbeddedToken.toApply("", null))
        assertNull(EmbeddedToken.toApply("  ", null))
    }

    @Test fun theBuiltTokenIsSavedOnce() {
        assertEquals(token, EmbeddedToken.toApply(" $token ", null))
        assertNull(EmbeddedToken.toApply(token, EmbeddedToken.hash(token)))
    }

    @Test fun aBuildWithAnotherTokenReplacesIt() {
        assertEquals(other, EmbeddedToken.toApply(other, EmbeddedToken.hash(token)))
    }
}
