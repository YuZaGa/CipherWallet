package com.cipherwallet.app

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object BackupCrypto {
    const val FORMAT = "cipherwallet-backup"
    const val VERSION = 3
    const val LEGACY_VERSION = 2
    const val MIN_PASSWORD_LENGTH = 12
    const val MAX_BACKUP_BYTES = 4 * 1024 * 1024

    private const val KDF_ARGON2ID = "Argon2id"
    private const val KDF_PBKDF2 = "PBKDF2WithHmacSHA256"
    private const val GCM_TAG_BITS = 128
    private val random = SecureRandom()

    fun passwordProblem(password: String): String? =
        if (password.length < MIN_PASSWORD_LENGTH) "Use at least $MIN_PASSWORD_LENGTH characters" else null

    private fun aadV3(memoryKiB: Int, iterations: Int, parallelism: Int): ByteArray =
        "$FORMAT|$VERSION|$KDF_ARGON2ID|$memoryKiB|$iterations|$parallelism".toByteArray(Charsets.UTF_8)

    private fun aadV2(iterations: Int): ByteArray =
        "$FORMAT|$LEGACY_VERSION|$KDF_PBKDF2|$iterations".toByteArray(Charsets.UTF_8)

    fun encrypt(password: String, items: List<VaultItem>): ByteArray {
        require(passwordProblem(password) == null) { "Backup password is too weak" }
        val salt = ByteArray(Kdf.SALT_BYTES).also { random.nextBytes(it) }
        val memoryKiB = Kdf.ARGON2_MEMORY_KIB
        val iterations = Kdf.ARGON2_ITERATIONS
        val parallelism = Kdf.ARGON2_PARALLELISM
        val key = Kdf.argon2id(password, salt, memoryKiB, iterations, parallelism)
        try {
            val payload = JSONObject()
            payload.put("format", FORMAT)
            payload.put("version", VERSION)
            payload.put("createdAt", System.currentTimeMillis())
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            payload.put("items", arr)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.updateAAD(aadV3(memoryKiB, iterations, parallelism))
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))

            val envelope = JSONObject()
            envelope.put("format", FORMAT)
            envelope.put("version", VERSION)
            envelope.put("kdf", KDF_ARGON2ID)
            envelope.put("memoryKiB", memoryKiB)
            envelope.put("iterations", iterations)
            envelope.put("parallelism", parallelism)
            envelope.put("salt", SecureStore.b64(salt))
            envelope.put("iv", SecureStore.b64(iv))
            envelope.put("ciphertext", SecureStore.b64(ciphertext))
            return envelope.toString().toByteArray(Charsets.UTF_8)
        } finally {
            key.fill(0)
        }
    }

    /** Decrypts a v3 (Argon2id) or legacy v2 (PBKDF2) backup. Returns null on any failure. */
    fun decrypt(bytes: ByteArray, password: String): List<VaultItem>? {
        if (bytes.isEmpty() || bytes.size > MAX_BACKUP_BYTES) return null
        return try {
            val envelope = JSONObject(String(bytes, Charsets.UTF_8))
            if (envelope.optString("format") != FORMAT) return null
            val version = envelope.optInt("version", -1)
            val salt = SecureStore.unb64(envelope.getString("salt"))
            val iv = SecureStore.unb64(envelope.getString("iv"))
            val ciphertext = SecureStore.unb64(envelope.getString("ciphertext"))
            if (salt.size !in 8..64 || iv.size != 12 || ciphertext.size !in 17..MAX_BACKUP_BYTES) return null

            val plain = when (version) {
                VERSION -> decryptV3(envelope, password, salt, iv, ciphertext)
                LEGACY_VERSION -> decryptV2(envelope, password, salt, iv, ciphertext)
                else -> null
            } ?: return null

            val payload = JSONObject(String(plain, Charsets.UTF_8))
            if (payload.optString("format") != FORMAT) return null
            if (payload.optInt("version", -1) != version) return null
            val arr = payload.optJSONArray("items") ?: return null
            val items = mutableListOf<VaultItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                items.add(VaultItem.fromJson(o))
            }
            items
        } catch (_: Exception) {
            null
        }
    }

    private fun decryptV3(
        envelope: JSONObject,
        password: String,
        salt: ByteArray,
        iv: ByteArray,
        ciphertext: ByteArray
    ): ByteArray? {
        if (envelope.optString("kdf") != KDF_ARGON2ID) return null
        val memoryKiB = envelope.optInt("memoryKiB", 0)
        val iterations = envelope.optInt("iterations", 0)
        val parallelism = envelope.optInt("parallelism", 0)
        if (!Kdf.isValidArgon2Params(memoryKiB, iterations, parallelism)) return null
        val key = Kdf.argon2id(password, salt, memoryKiB, iterations, parallelism)
        return try {
            decryptAesGcm(key, iv, ciphertext, aadV3(memoryKiB, iterations, parallelism))
        } finally {
            key.fill(0)
        }
    }

    private fun decryptV2(
        envelope: JSONObject,
        password: String,
        salt: ByteArray,
        iv: ByteArray,
        ciphertext: ByteArray
    ): ByteArray? {
        val kdf = envelope.optString("kdf", KDF_PBKDF2)
        if (kdf != KDF_PBKDF2) return null
        val iterations = envelope.optInt("iterations", 0)
        if (iterations !in Kdf.PBKDF2_ITERATIONS_MIN..Kdf.PBKDF2_ITERATIONS_MAX) return null
        val key = Kdf.pbkdf2(password, salt, iterations)
        return try {
            decryptAesGcm(key, iv, ciphertext, aadV2(iterations))
        } finally {
            key.fill(0)
        }
    }

    private fun decryptAesGcm(key: ByteArray, iv: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray? =
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            null
        }

    /** Test helper: builds a version-2 PBKDF2 envelope so legacy restore support can be verified. */
    internal fun encryptLegacyV2ForTest(password: String, items: List<VaultItem>, iterations: Int = Kdf.LEGACY_PBKDF2_ITERATIONS): ByteArray {
        val salt = ByteArray(Kdf.SALT_BYTES).also { random.nextBytes(it) }
        val key = Kdf.pbkdf2(password, salt, iterations)
        try {
            val payload = JSONObject()
            payload.put("format", FORMAT)
            payload.put("version", LEGACY_VERSION)
            payload.put("createdAt", System.currentTimeMillis())
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            payload.put("items", arr)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.updateAAD(aadV2(iterations))
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))
            val envelope = JSONObject()
            envelope.put("format", FORMAT)
            envelope.put("version", LEGACY_VERSION)
            envelope.put("kdf", KDF_PBKDF2)
            envelope.put("iterations", iterations)
            envelope.put("salt", SecureStore.b64(salt))
            envelope.put("iv", SecureStore.b64(iv))
            envelope.put("ciphertext", SecureStore.b64(ciphertext))
            return envelope.toString().toByteArray(Charsets.UTF_8)
        } finally {
            key.fill(0)
        }
    }
}
