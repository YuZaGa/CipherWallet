package com.cipherwallet.app

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Parameters and ciphertext needed to unwrap a vault database key with a PIN. */
data class WrappedKeyRecord(
    val kdf: String,
    val salt: ByteArray,
    val iv: ByteArray,
    val wrapped: ByteArray,
    val memoryKiB: Int = 0,
    val iterations: Int = 0,
    val parallelism: Int = 0
)

/** Pure-JVM PIN key wrapping (Argon2id + AES-256-GCM), separated from Android storage for testing. */
object CredentialCrypto {
    private const val GCM_TAG_BITS = 128
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private val random = SecureRandom()

    fun newDatabaseKey(): ByteArray = ByteArray(Kdf.KEY_BYTES).also { random.nextBytes(it) }

    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also { random.nextBytes(it) }

    /** Wraps [dbKey] under a key derived from [pin] using the current Argon2id parameters. */
    fun wrapNew(pin: String, dbKey: ByteArray, salt: ByteArray = newSalt()): WrappedKeyRecord {
        val kek = Kdf.argon2id(pin, salt, Kdf.ARGON2_MEMORY_KIB, Kdf.ARGON2_ITERATIONS, Kdf.ARGON2_PARALLELISM)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"))
            val iv = cipher.iv
            val wrapped = cipher.doFinal(dbKey)
            WrappedKeyRecord(
                kdf = Kdf.ARGON2ID,
                salt = salt,
                iv = iv,
                wrapped = wrapped,
                memoryKiB = Kdf.ARGON2_MEMORY_KIB,
                iterations = Kdf.ARGON2_ITERATIONS,
                parallelism = Kdf.ARGON2_PARALLELISM
            )
        } finally {
            kek.fill(0)
        }
    }

    /** Returns the database key if [pin] is correct, otherwise null. */
    fun unwrap(pin: String, record: WrappedKeyRecord): ByteArray? {
        if (record.salt.size !in 8..64 || record.iv.size != IV_BYTES || record.wrapped.size < 17) return null
        val kek = try {
            when (record.kdf) {
                Kdf.ARGON2ID -> {
                    if (!Kdf.isValidArgon2Params(record.memoryKiB, record.iterations, record.parallelism)) return null
                    Kdf.argon2id(pin, record.salt, record.memoryKiB, record.iterations, record.parallelism)
                }
                Kdf.PBKDF2_SHA256 -> {
                    if (record.iterations !in Kdf.PBKDF2_ITERATIONS_MIN..Kdf.PBKDF2_ITERATIONS_MAX) return null
                    Kdf.pbkdf2(pin, record.salt, record.iterations)
                }
                else -> return null
            }
        } catch (_: Exception) {
            return null
        }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, record.iv))
            cipher.doFinal(record.wrapped)
        } catch (_: Exception) {
            null
        } finally {
            kek.fill(0)
        }
    }

    fun isLegacy(record: WrappedKeyRecord): Boolean = record.kdf == Kdf.PBKDF2_SHA256

    /** Builds a legacy PBKDF2 record; used for migration support and tests only. */
    fun wrapLegacyPbkdf2(pin: String, dbKey: ByteArray, salt: ByteArray, iterations: Int = Kdf.LEGACY_PBKDF2_ITERATIONS): WrappedKeyRecord {
        val kek = Kdf.pbkdf2(pin, salt, iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"))
            WrappedKeyRecord(
                kdf = Kdf.PBKDF2_SHA256,
                salt = salt,
                iv = cipher.iv,
                wrapped = cipher.doFinal(dbKey),
                memoryKiB = 0,
                iterations = iterations,
                parallelism = 0
            )
        } finally {
            kek.fill(0)
        }
    }
}
