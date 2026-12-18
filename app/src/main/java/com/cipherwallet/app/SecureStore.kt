package com.cipherwallet.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class SecureStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("cipherwallet_prefs", Context.MODE_PRIVATE)

    private val pinSaltKey = "pin_salt"
    private val pinIterationsKey = "pin_iterations"
    private val pinIvKey = "pin_iv"
    private val pinWrappedKey = "pin_wrapped_key"
    private val bioEnabledKey = "bio_enabled"
    private val bioIvKey = "bio_iv"
    private val bioWrappedKey = "bio_wrapped_key"
    private val failedKey = "failed_attempts"
    private val lockoutUntilKey = "lockout_until"
    private val autoLockKey = "auto_lock"
    private val lastBackupKey = "last_backup"
    private val demoSeededKey = "demo_seeded"
    private val compromisedKey = "compromised_cards"

    // Old prototype keys, used only to detect and clean up a legacy install.
    private val legacyPinHashKey = "pin_hash"
    private val legacyDbKeyKey = "db_key_wrapped"
    private val legacyBiometricKey = "biometric_enabled"

    fun hasLegacyVault(): Boolean =
        prefs.contains(legacyPinHashKey) || prefs.contains(legacyDbKeyKey)

    /** Cleans up the first prototype's weaker credential format so a fresh, hardened vault is created. */
    fun migrateLegacyIfNeeded(): Boolean {
        if (!hasLegacyVault()) return false
        prefs.edit()
            .remove(legacyPinHashKey)
            .remove(legacyDbKeyKey)
            .remove(legacyBiometricKey)
            .remove(pinSaltKey)
            .remove(pinIterationsKey)
            .remove(pinIvKey)
            .remove(pinWrappedKey)
            .remove(bioEnabledKey)
            .remove(bioIvKey)
            .remove(bioWrappedKey)
            .remove(failedKey)
            .remove(lockoutUntilKey)
            .remove(lastBackupKey)
            .remove(compromisedKey)
            .putBoolean(demoSeededKey, false)
            .apply()
        deleteKeystoreEntry(LEGACY_KEY_ALIAS)
        deleteKeystoreEntry(BIO_KEY_ALIAS)
        return true
    }

    fun hasVault(): Boolean = prefs.contains(pinWrappedKey)

    fun createVault(pin: String): ByteArray {
        val dbKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val pinKey = deriveKey(pin, salt, PIN_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(pinKey, "AES"))
        val iv = cipher.iv
        val wrapped = cipher.doFinal(dbKey)

        deleteKeystoreEntry(BIO_KEY_ALIAS)
        prefs.edit()
            .putString(pinSaltKey, b64(salt))
            .putInt(pinIterationsKey, PIN_ITERATIONS)
            .putString(pinIvKey, b64(iv))
            .putString(pinWrappedKey, b64(wrapped))
            .putBoolean(bioEnabledKey, false)
            .remove(bioIvKey)
            .remove(bioWrappedKey)
            .putInt(failedKey, 0)
            .putLong(lockoutUntilKey, 0L)
            .putBoolean(demoSeededKey, false)
            .apply()
        return dbKey
    }

    /** Returns the DB key if the PIN is correct, otherwise null. */
    fun unlockWithPin(pin: String): ByteArray? {
        val salt = prefs.getString(pinSaltKey, null)?.let { unb64(it) } ?: return null
        val iterations = prefs.getInt(pinIterationsKey, PIN_ITERATIONS)
        val iv = prefs.getString(pinIvKey, null)?.let { unb64(it) } ?: return null
        val wrapped = prefs.getString(pinWrappedKey, null)?.let { unb64(it) } ?: return null
        return try {
            val pinKey = deriveKey(pin, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(pinKey, "AES"), GCMParameterSpec(128, iv))
            cipher.doFinal(wrapped)
        } catch (_: Exception) {
            null
        }
    }

    /** Re-wraps the existing DB key under a new PIN. Validates the current PIN first. */
    fun changePin(currentPin: String, newPin: String): String? {
        val dbKey = unlockWithPin(currentPin) ?: return "Current PIN is incorrect"
        return try {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val pinKey = deriveKey(newPin, salt, PIN_ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(pinKey, "AES"))
            val iv = cipher.iv
            val wrapped = cipher.doFinal(dbKey)
            prefs.edit()
                .putString(pinSaltKey, b64(salt))
                .putInt(pinIterationsKey, PIN_ITERATIONS)
                .putString(pinIvKey, b64(iv))
                .putString(pinWrappedKey, b64(wrapped))
                .putInt(failedKey, 0)
                .putLong(lockoutUntilKey, 0L)
                .apply()
            dbKey.fill(0)
            null
        } catch (_: Exception) {
            dbKey.fill(0)
            "Couldn't update PIN. Please try again."
        }
    }

    // ---------- Biometric: authentication-bound Keystore key ----------

    fun biometricEnrolled(): Boolean = prefs.getBoolean(bioEnabledKey, false)

    /**
     * Prepares an encryption cipher backed by a per-use, biometric-bound Keystore key.
     * The returned Cipher must be passed to BiometricPrompt via CryptoObject before use.
     */
    fun prepareBiometricEnrollCipher(): Cipher {
        return try {
            initEnrollCipher()
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteKeystoreEntry(BIO_KEY_ALIAS)
            initEnrollCipher()
        }
    }

    private fun initEnrollCipher(): Cipher {
        val key = getOrCreateBiometricKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher
    }

    fun finishBiometricEnroll(cipher: Cipher, dbKey: ByteArray): Boolean {
        return try {
            val encrypted = cipher.doFinal(dbKey)
            val iv = cipher.iv
            prefs.edit()
                .putString(bioIvKey, b64(iv))
                .putString(bioWrappedKey, b64(encrypted))
                .putBoolean(bioEnabledKey, true)
                .apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Prepares a decryption cipher backed by the biometric-bound Keystore key.
     * The returned Cipher must be authenticated through BiometricPrompt.CryptoObject.
     */
    fun prepareBiometricUnlockCipher(): Cipher? {
        if (!biometricEnrolled()) return null
        val iv = prefs.getString(bioIvKey, null)?.let { unb64(it) } ?: run {
            disableBiometric()
            return null
        }
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val secretKey = (ks.getEntry(BIO_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            if (secretKey == null) {
                disableBiometric()
                return null
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            cipher
        } catch (_: Exception) {
            disableBiometric()
            null
        }
    }

    fun finishBiometricUnlock(cipher: Cipher): ByteArray? {
        val wrapped = prefs.getString(bioWrappedKey, null)?.let { unb64(it) } ?: return null
        return try {
            cipher.doFinal(wrapped)
        } catch (_: Exception) {
            disableBiometric()
            null
        }
    }

    fun disableBiometric() {
        prefs.edit()
            .putBoolean(bioEnabledKey, false)
            .remove(bioIvKey)
            .remove(bioWrappedKey)
            .apply()
        deleteKeystoreEntry(BIO_KEY_ALIAS)
    }

    private fun getOrCreateBiometricKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getEntry(BIO_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val useStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        return try {
            generateBiometricKey(strongBox = useStrongBox)
        } catch (_: Exception) {
            if (useStrongBox) generateBiometricKey(strongBox = false) else throw IllegalStateException("Biometric key unavailable")
        }
    }

    private fun generateBiometricKey(strongBox: Boolean): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            BIO_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .setRandomizedEncryptionRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setUnlockedDeviceRequired(true)
            if (strongBox) builder.setIsStrongBoxBacked(true)
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun deleteKeystoreEntry(alias: String) {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(alias)) ks.deleteEntry(alias)
        } catch (_: Exception) {
        }
    }

    // ---------- PIN attempt throttling ----------

    fun failedAttempts(): Int = prefs.getInt(failedKey, 0)

    fun lockoutUntil(): Long = prefs.getLong(lockoutUntilKey, 0L)

    fun recordFailedAttempt(): Pair<Int, Long> {
        val failed = prefs.getInt(failedKey, 0) + 1
        val lockoutSeconds = if (failed >= 5) {
            val exponent = (failed - 5).coerceIn(0, 5)
            minOf(300L, 30L * (1L shl exponent))
        } else {
            0L
        }
        val until = if (lockoutSeconds > 0) System.currentTimeMillis() + lockoutSeconds * 1000L else prefs.getLong(lockoutUntilKey, 0L)
        prefs.edit()
            .putInt(failedKey, failed)
            .putLong(lockoutUntilKey, until)
            .apply()
        return failed to lockoutSeconds
    }

    fun resetAttempts() {
        prefs.edit()
            .putInt(failedKey, 0)
            .putLong(lockoutUntilKey, 0L)
            .apply()
    }

    // ---------- Preferences ----------

    var autoLock: String
        get() = prefs.getString(autoLockKey, "30S") ?: "30S"
        set(value) { prefs.edit().putString(autoLockKey, value).apply() }

    var lastBackup: String?
        get() = prefs.getString(lastBackupKey, null)
        set(value) { prefs.edit().putString(lastBackupKey, value).apply() }

    var demoSeeded: Boolean
        get() = prefs.getBoolean(demoSeededKey, false)
        set(value) { prefs.edit().putBoolean(demoSeededKey, value).apply() }

    var compromised: Set<String>
        get() = prefs.getStringSet(compromisedKey, emptySet())?.toSet() ?: emptySet()
        set(value) { prefs.edit().putStringSet(compromisedKey, value).apply() }

    fun wipeCredentials() {
        prefs.edit()
            .remove(pinSaltKey)
            .remove(pinIterationsKey)
            .remove(pinIvKey)
            .remove(pinWrappedKey)
            .remove(bioEnabledKey)
            .remove(bioIvKey)
            .remove(bioWrappedKey)
            .remove(failedKey)
            .remove(lockoutUntilKey)
            .remove(lastBackupKey)
            .remove(compromisedKey)
            .putBoolean(demoSeededKey, true)
            .apply()
        deleteKeystoreEntry(BIO_KEY_ALIAS)
        deleteKeystoreEntry(LEGACY_KEY_ALIAS)
    }

    companion object {
        private const val BIO_KEY_ALIAS = "cipherwallet_biometric_key_v2"
        private const val LEGACY_KEY_ALIAS = "cipherwallet_master_key_v1"
        const val PIN_ITERATIONS = 600_000

        fun deriveKey(pin: String, salt: ByteArray, iterations: Int): ByteArray {
            val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }

        fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
        fun unb64(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)
    }
}
