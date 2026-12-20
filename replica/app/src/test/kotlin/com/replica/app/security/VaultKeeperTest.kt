package com.replica.app.security

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 保险库密文拆包的纯逻辑单测（不依赖 AndroidKeyStore）。 */
class VaultKeeperTest {

    @Test
    fun `split payload separates 12-byte iv and body`() {
        val iv = ByteArray(12) { it.toByte() }
        val body = byteArrayOf(1, 2, 3, 4, 5)
        val payload = Base64.getEncoder().encodeToString(iv + body)
        val (gotIv, gotBody) = VaultKeeper.splitPayload(payload)
        assertTrue(iv.contentEquals(gotIv))
        assertTrue(body.contentEquals(gotBody))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `too short payload is rejected`() {
        VaultKeeper.splitPayload(Base64.getEncoder().encodeToString(ByteArray(5)))
    }

    @Test
    fun `gcm constants are standard`() {
        assertEquals(12, VaultKeeper.GCM_IV_BYTES)
        assertEquals(128, VaultKeeper.GCM_TAG_BITS)
    }
}
