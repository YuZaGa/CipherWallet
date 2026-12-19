package com.cipherwallet.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class KdfTest {
    private val salt = ByteArray(16) { it.toByte() }

    @Test
    fun argon2idIsDeterministicAndKeySized() {
        val a = Kdf.argon2id("123456", salt, memoryKiB = 19_456, iterations = 1, parallelism = 1)
        val b = Kdf.argon2id("123456", salt, memoryKiB = 19_456, iterations = 1, parallelism = 1)
        assertEquals(32, a.size)
        assertArrayEquals(a, b)
    }

    @Test
    fun argon2idChangesWithPinAndSalt() {
        val base = Kdf.argon2id("123456", salt, memoryKiB = 19_456, iterations = 1, parallelism = 1)
        val otherPin = Kdf.argon2id("123457", salt, memoryKiB = 19_456, iterations = 1, parallelism = 1)
        val otherSalt = Kdf.argon2id(
            "123456",
            ByteArray(16) { (it + 1).toByte() },
            memoryKiB = 19_456,
            iterations = 1,
            parallelism = 1
        )
        assertFalse(base.contentEquals(otherPin))
        assertFalse(base.contentEquals(otherSalt))
    }

    @Test
    fun parameterBoundsAreEnforced() {
        assertTrue(Kdf.isValidArgon2Params(Kdf.ARGON2_MEMORY_KIB, Kdf.ARGON2_ITERATIONS, Kdf.ARGON2_PARALLELISM))
        assertFalse(Kdf.isValidArgon2Params(1024, 3, 1))
        assertFalse(Kdf.isValidArgon2Params(Kdf.ARGON2_MEMORY_KIB, 0, 1))
        assertFalse(Kdf.isValidArgon2Params(Kdf.ARGON2_MEMORY_KIB, 3, 99))
        assertThrows(IllegalArgumentException::class.java) {
            Kdf.argon2id("123456", salt, memoryKiB = 1024, iterations = 1, parallelism = 1)
        }
    }

    @Test
    fun pbkdf2LegacyDerivationStillWorks() {
        val a = Kdf.pbkdf2("123456", salt, iterations = 100_000)
        val b = Kdf.pbkdf2("123456", salt, iterations = 100_000)
        val c = Kdf.pbkdf2("654321", salt, iterations = 100_000)
        assertEquals(32, a.size)
        assertArrayEquals(a, b)
        assertFalse(a.contentEquals(c))
    }
}
