package com.cipherwallet.app

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Password-based key derivation.
 *
 * New vault keys and backups use Argon2id (memory-hard). The PBKDF2 helper is kept so existing
 * prototype vaults and version-2 backups can still be opened and upgraded.
 */
object Kdf {
    const val ARGON2ID = "argon2id"
    const val PBKDF2_SHA256 = "pbkdf2-sha256"

    const val SALT_BYTES = 16
    const val KEY_BYTES = 32

    // 64 MiB / t=3 / p=1: noticeably slower than PBKDF2 for offline guessing while staying usable on a phone.
    const val ARGON2_MEMORY_KIB = 65_536
    const val ARGON2_ITERATIONS = 3
    const val ARGON2_PARALLELISM = 1

    const val ARGON2_MEMORY_KIB_MIN = 19_456
    const val ARGON2_MEMORY_KIB_MAX = 262_144
    const val ARGON2_ITERATIONS_MIN = 1
    const val ARGON2_ITERATIONS_MAX = 10
    const val ARGON2_PARALLELISM_MIN = 1
    const val ARGON2_PARALLELISM_MAX = 4

    const val LEGACY_PBKDF2_ITERATIONS = 600_000
    const val PBKDF2_ITERATIONS_MIN = 100_000
    const val PBKDF2_ITERATIONS_MAX = 5_000_000

    fun isValidArgon2Params(memoryKiB: Int, iterations: Int, parallelism: Int): Boolean =
        memoryKiB in ARGON2_MEMORY_KIB_MIN..ARGON2_MEMORY_KIB_MAX &&
            iterations in ARGON2_ITERATIONS_MIN..ARGON2_ITERATIONS_MAX &&
            parallelism in ARGON2_PARALLELISM_MIN..ARGON2_PARALLELISM_MAX

    fun argon2id(
        secret: String,
        salt: ByteArray,
        memoryKiB: Int = ARGON2_MEMORY_KIB,
        iterations: Int = ARGON2_ITERATIONS,
        parallelism: Int = ARGON2_PARALLELISM,
        lengthBytes: Int = KEY_BYTES
    ): ByteArray {
        require(isValidArgon2Params(memoryKiB, iterations, parallelism)) { "Invalid Argon2id parameters" }
        val password = secret.toCharArray()
        try {
            val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withIterations(iterations)
                .withMemoryAsKB(memoryKiB)
                .withParallelism(parallelism)
                .withSalt(salt)
                .build()
            val generator = Argon2BytesGenerator()
            generator.init(params)
            val out = ByteArray(lengthBytes)
            generator.generateBytes(password, out)
            return out
        } finally {
            password.fill('\u0000')
        }
    }

    fun pbkdf2(
        secret: String,
        salt: ByteArray,
        iterations: Int,
        lengthBytes: Int = KEY_BYTES
    ): ByteArray {
        val chars = secret.toCharArray()
        try {
            val spec = PBEKeySpec(chars, salt, iterations, lengthBytes * 8)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            chars.fill('\u0000')
        }
    }
}
