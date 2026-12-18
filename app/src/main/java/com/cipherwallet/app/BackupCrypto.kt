package com.cipherwallet.app

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object BackupCrypto {
    private const val ITERATIONS = 600_000
    private const val FORMAT = "cipherwallet-backup"
    private const val VERSION = 2

    private fun aad(iterations: Int): ByteArray =
        "cipherwallet-backup|$VERSION|PBKDF2WithHmacSHA256|$iterations".toByteArray(Charsets.UTF_8)

    fun encrypt(password: String, items: List<VaultItem>): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = derive(password, salt, ITERATIONS)

        val payload = JSONObject()
        payload.put("format", FORMAT)
        payload.put("version", VERSION)
        payload.put("createdAt", System.currentTimeMillis())
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        payload.put("items", arr)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        cipher.updateAAD(aad(ITERATIONS))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))

        val envelope = JSONObject()
        envelope.put("format", FORMAT)
        envelope.put("version", VERSION)
        envelope.put("kdf", "PBKDF2WithHmacSHA256")
        envelope.put("iterations", ITERATIONS)
        envelope.put("salt", SecureStore.b64(salt))
        envelope.put("iv", SecureStore.b64(iv))
        envelope.put("ciphertext", SecureStore.b64(ciphertext))
        return envelope.toString().toByteArray(Charsets.UTF_8)
    }

    fun decrypt(bytes: ByteArray, password: String): List<VaultItem>? {
        return try {
            val envelope = JSONObject(String(bytes, Charsets.UTF_8))
            if (envelope.optString("format") != FORMAT) return null
            if (envelope.optInt("version", -1) != VERSION) return null
            val iterations = envelope.optInt("iterations", 0)
            if (iterations !in 100_000..5_000_000) return null
            val salt = SecureStore.unb64(envelope.getString("salt"))
            val iv = SecureStore.unb64(envelope.getString("iv"))
            val ciphertext = SecureStore.unb64(envelope.getString("ciphertext"))
            val key = derive(password, salt, iterations)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad(iterations))
            val plain = cipher.doFinal(ciphertext)
            val payload = JSONObject(String(plain, Charsets.UTF_8))
            if (payload.optString("format") != FORMAT) return null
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

    private fun derive(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
}
