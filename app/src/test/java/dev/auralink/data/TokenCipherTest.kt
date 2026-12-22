package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class TokenCipherTest {
    private fun newKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun encryptAndDecryptRoundTrip() {
        val key = newKey()
        val token = "fake-write-token-0123456789"
        val sealed = TokenCipher.encrypt(token, key)
        assertTrue(TokenCipher.isSealed(sealed))
        assertTrue(sealed.startsWith(TokenCipher.PREFIX))
        assertFalse(sealed.contains(token))
        assertEquals(token, TokenCipher.decrypt(sealed, key))
    }

    @Test
    fun unicodeAndEmptyTokensRoundTrip() {
        val key = newKey()
        assertEquals("设备令牌-🔐", TokenCipher.decrypt(TokenCipher.encrypt("设备令牌-🔐", key), key))
        assertEquals("", TokenCipher.decrypt(TokenCipher.encrypt("", key), key))
    }

    @Test
    fun randomizedIvProducesDifferentCiphertexts() {
        val key = newKey()
        val first = TokenCipher.encrypt("same-token", key)
        val second = TokenCipher.encrypt("same-token", key)
        assertNotEquals(first, second)
        assertEquals("same-token", TokenCipher.decrypt(first, key))
        assertEquals("same-token", TokenCipher.decrypt(second, key))
    }

    @Test
    fun wrongKeyOrTamperedCiphertextReturnsNull() {
        val key = newKey()
        val otherKey = newKey()
        val sealed = TokenCipher.encrypt("secret-token", key)
        assertNull(TokenCipher.decrypt(sealed, otherKey))

        val raw = sealed.removePrefix(TokenCipher.PREFIX)
        val tampered = raw.dropLast(2) + if (raw.takeLast(2) == "AA") "AB" else "AA"
        assertNull(TokenCipher.decrypt(TokenCipher.PREFIX + tampered, key))

        assertNull(TokenCipher.decrypt("not-a-sealed-value", key))
        assertNull(TokenCipher.decrypt(TokenCipher.PREFIX + "!!!", key))
    }

    @Test
    fun plaintextIsNotMistakenForSealed() {
        assertFalse(TokenCipher.isSealed("fake-write-token"))
        val key = newKey()
        assertNull(TokenCipher.decrypt("fake-write-token", key))
    }
}
