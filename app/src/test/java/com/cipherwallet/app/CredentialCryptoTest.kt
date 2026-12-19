package com.cipherwallet.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialCryptoTest {
    private val dbKey = ByteArray(32) { (it + 1).toByte() }

    @Test
    fun argon2WrapRoundTrip() {
        val record = CredentialCrypto.wrapNew("123456", dbKey)
        assertEquals(Kdf.ARGON2ID, record.kdf)
        assertEquals(Kdf.ARGON2_MEMORY_KIB, record.memoryKiB)
        assertFalse(CredentialCrypto.isLegacy(record))
        assertArrayEquals(dbKey, CredentialCrypto.unwrap("123456", record))
    }

    @Test
    fun wrongPinReturnsNull() {
        val record = CredentialCrypto.wrapNew("123456", dbKey)
        assertNull(CredentialCrypto.unwrap("654321", record))
    }

    @Test
    fun tamperedCiphertextReturnsNull() {
        val record = CredentialCrypto.wrapNew("123456", dbKey)
        val tampered = record.copy(wrapped = record.wrapped.copyOf().also { it[0] = (it[0].toInt() xor 0x01).toByte() })
        assertNull(CredentialCrypto.unwrap("123456", tampered))
    }

    @Test
    fun invalidParametersReturnNullInsteadOfThrowing() {
        val record = CredentialCrypto.wrapNew("123456", dbKey)
        assertNull(CredentialCrypto.unwrap("123456", record.copy(kdf = "scrypt")))
        assertNull(CredentialCrypto.unwrap("123456", record.copy(memoryKiB = 1)))
        assertNull(CredentialCrypto.unwrap("123456", record.copy(iterations = 0)))
        assertNull(CredentialCrypto.unwrap("123456", record.copy(parallelism = 0)))
        assertNull(CredentialCrypto.unwrap("123456", record.copy(iv = ByteArray(3))))
    }

    @Test
    fun legacyPbkdf2RecordUnwraps() {
        val salt = ByteArray(16) { 7 }
        val legacy = CredentialCrypto.wrapLegacyPbkdf2("123456", dbKey, salt, iterations = 100_000)
        assertTrue(CredentialCrypto.isLegacy(legacy))
        assertEquals(Kdf.PBKDF2_SHA256, legacy.kdf)
        val unwrapped = CredentialCrypto.unwrap("123456", legacy)
        assertNotNull(unwrapped)
        assertArrayEquals(dbKey, unwrapped)
        assertNull(CredentialCrypto.unwrap("000000", legacy))
    }
}
