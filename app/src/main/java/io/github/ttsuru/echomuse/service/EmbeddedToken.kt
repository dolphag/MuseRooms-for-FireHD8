package io.github.ttsuru.echomuse.service

import jp.nuits.muse.protocol.GadgetStateStore

/**
 * An SDK token built into the app (museSdkToken in local.properties, or MUSE_SDK_TOKEN), so a
 * device needs no token typed in. It is saved once per built token: a token set later on the
 * device stays until a build carries a different one.
 */
object EmbeddedToken {
    /**
     * The token to save now, or null. [appliedHash] is the SHA-256 of the built token saved last
     * time (only the hash is kept, never the token).
     */
    fun toApply(embedded: String, appliedHash: String?): String? {
        val token = embedded.trim()
        if (token.isEmpty()) return null
        if (GadgetStateStore.sha256Hex(token) == appliedHash) return null
        return token
    }

    fun hash(token: String): String = GadgetStateStore.sha256Hex(token.trim())
}
