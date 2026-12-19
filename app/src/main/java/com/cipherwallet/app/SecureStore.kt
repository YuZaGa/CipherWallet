package com.cipherwallet.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Two independent vault slots. Each has its own wrapped key, encrypted database, and Keystore alias. */
enum class VaultSlot(val dbName: String, internal val keyPrefix: String, internal val bioAlias: String) {
    REAL("cipherwallet.db", "", "cipherwallet_biometric_key_v2"),
    DECOY("cipherwallet_decoy.db", "decoy_", "cipherwallet_biometric_key_decoy_v2")
}

data class UnlockResult(val slot: VaultSlot, val key: ByteArray)

object LockoutPolicy {
    /** 0 for the first four failures, then 30s doubling up to 5 minutes. */
    fun delaySeconds(failedAttempts: Int): Long {
        if (failedAttempts < 5) return 0L
        val exponent = (failedAttempts - 5).coerceIn(0, 5)
        return minOf(300L, 30L * (1L shl exponent))
    }
}

class SecureStore(context: Context, prefsName: String = DEFAULT_PREFS) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private val pinKdfKey = "pin_kdf"
    private val pinSaltKey = "pin_salt"
    private val pinMemoryKey = "pin_memory_kib"
    private val pinIterationsKey = "pin_iterations"
    private val pinParallelismKey = "pin_parallelism"
    private val pinIvKey = "pin_iv"
    private val pinWrappedKey = "pin_wrapped_key"
    private val bioEnabledKey = "bio_enabled"
    private val bioIvKey = "bio_iv"
    private val bioWrappedKey = "bio_wrapped_key"
    private val failedKey = "failed_attempts"
    private val lockoutUntilKey = "lockout_until"
    private val autoLockKey = "auto_lock"
    private val lastBackupKey = "last_backup"
    private val legacyCompromisedKey = "compromised_cards"

    // Old prototype keys, used only to detect and clean up a legacy install.
    private val legacyPinHashKey = "pin_hash"
    private val legacyDbKeyKey = "db_key_wrapped"
    private val legacyBiometricKey = "biometric_enabled"

    private fun k(slot: VaultSlot, name: String): String = slot.keyPrefix + name

    fun hasLegacyVault(): Boolean =
        prefs.contains(legacyPinHashKey) || prefs.contains(legacyDbKeyKey)

    /** Cleans up the first prototype's weaker credential format so a fresh, hardened vault is created. */
    fun migrateLegacyIfNeeded(): Boolean {
        if (!hasLegacyVault()) return false
        val editor = prefs.edit()
            .remove(legacyPinHashKey)
            .remove(legacyDbKeyKey)
            .remove(legacyBiometricKey)
            .remove(failedKey)
            .remove(lockoutUntilKey)
            .remove(lastBackupKey)
            .remove(legacyCompromisedKey)
        VaultSlot.entries.forEach { slot ->
            listOf(
                pinKdfKey, pinSaltKey, pinMemoryKey, pinIterationsKey, pinParallelismKey,
                pinIvKey, pinWrappedKey, bioEnabledKey, bioIvKey, bioWrappedKey
            ).forEach { editor.remove(k(slot, it)) }
        }
        editor.apply()
        VaultSlot.entries.forEach { deleteKeystoreEntry(it.bioAlias) }
        deleteKeystoreEntry(LEGACY_KEY_ALIAS)
        return true
    }

    fun hasVault(slot: VaultSlot = VaultSlot.REAL): Boolean = prefs.contains(k(slot, pinWrappedKey))

    fun hasDecoy(): Boolean = hasVault(VaultSlot.DECOY)

    // ---------- Key wrapping ----------

    private fun readRecord(slot: VaultSlot): WrappedKeyRecord? {
        val salt = prefs.getString(k(slot, pinSaltKey), null)?.let { unb64(it) } ?: return null
        val iv = prefs.getString(k(slot, pinIvKey), null)?.let { unb64(it) } ?: return null
        val wrapped = prefs.getString(k(slot, pinWrappedKey), null)?.let { unb64(it) } ?: return null
        val kdf = prefs.getString(k(slot, pinKdfKey), null) ?: Kdf.PBKDF2_SHA256
        val iterations = if (kdf == Kdf.ARGON2ID) {
            prefs.getInt(k(slot, pinIterationsKey), Kdf.ARGON2_ITERATIONS)
        } else {
            prefs.getInt(k(slot, pinIterationsKey), Kdf.LEGACY_PBKDF2_ITERATIONS)
        }
        return WrappedKeyRecord(
            kdf = kdf,
            salt = salt,
            iv = iv,
            wrapped = wrapped,
            memoryKiB = prefs.getInt(k(slot, pinMemoryKey), 0),
            iterations = iterations,
            parallelism = prefs.getInt(k(slot, pinParallelismKey), 0)
        )
    }

    private fun storeRecord(editor: android.content.SharedPreferences.Editor, slot: VaultSlot, record: WrappedKeyRecord) {
        editor
            .putString(k(slot, pinKdfKey), record.kdf)
            .putString(k(slot, pinSaltKey), b64(record.salt))
            .putInt(k(slot, pinMemoryKey), record.memoryKiB)
            .putInt(k(slot, pinIterationsKey), record.iterations)
            .putInt(k(slot, pinParallelismKey), record.parallelism)
            .putString(k(slot, pinIvKey), b64(record.iv))
            .putString(k(slot, pinWrappedKey), b64(record.wrapped))
    }

    fun createVault(pin: String, slot: VaultSlot = VaultSlot.REAL): ByteArray {
        val dbKey = CredentialCrypto.newDatabaseKey()
        val record = CredentialCrypto.wrapNew(pin, dbKey)
        deleteKeystoreEntry(slot.bioAlias)
        val editor = prefs.edit()
        storeRecord(editor, slot, record)
        editor
            .putBoolean(k(slot, bioEnabledKey), false)
            .remove(k(slot, bioIvKey))
            .remove(k(slot, bioWrappedKey))
            .putInt(failedKey, 0)
            .putLong(lockoutUntilKey, 0L)
            .apply()
        return dbKey
    }

    /** Returns the DB key if the PIN is correct for [slot], otherwise null. Upgrades legacy PBKDF2 wraps. */
    fun unlockWithPin(pin: String, slot: VaultSlot): ByteArray? {
        val record = readRecord(slot) ?: return null
        val key = CredentialCrypto.unwrap(pin, record) ?: return null
        if (CredentialCrypto.isLegacy(record)) {
            try {
                val upgraded = CredentialCrypto.wrapNew(pin, key)
                val editor = prefs.edit()
                storeRecord(editor, slot, upgraded)
                editor.apply()
            } catch (_: Exception) {
            }
        }
        return key
    }

    /** True if [pin] is the PIN for [slot] (no legacy upgrade side effect). */
    fun matchesPin(pin: String, slot: VaultSlot): Boolean {
        val record = readRecord(slot) ?: return false
        val key = CredentialCrypto.unwrap(pin, record) ?: return false
        key.fill(0)
        return true
    }

    /**
     * Checks both slots when a decoy exists so unlock work does not trivially distinguish the two.
     * Returns the slot whose wrapped key opened, or null.
     */
    fun unlockAnySlot(pin: String): UnlockResult? {
        val real = unlockWithPin(pin, VaultSlot.REAL)
        val decoy = if (hasDecoy()) unlockWithPin(pin, VaultSlot.DECOY) else null
        return when {
            real != null -> {
                decoy?.fill(0)
                UnlockResult(VaultSlot.REAL, real)
            }
            decoy != null -> UnlockResult(VaultSlot.DECOY, decoy)
            else -> null
        }
    }

    /** Re-wraps the existing DB key under a new PIN. Validates the current PIN first. */
    fun changePin(currentPin: String, newPin: String, slot: VaultSlot): String? {
        val other = if (slot == VaultSlot.REAL) VaultSlot.DECOY else VaultSlot.REAL
        if (hasVault(other) && matchesPin(newPin, other)) return "Choose a different PIN"
        val dbKey = unlockWithPin(currentPin, slot) ?: return "Current PIN is incorrect"
        return try {
            val record = CredentialCrypto.wrapNew(newPin, dbKey)
            val editor = prefs.edit()
            storeRecord(editor, slot, record)
            editor
                .putInt(failedKey, 0)
                .putLong(lockoutUntilKey, 0L)
                .apply()
            null
        } catch (_: Exception) {
            "Couldn't update PIN. Please try again."
        } finally {
            dbKey.fill(0)
        }
    }

    // ---------- Decoy vault ----------

    /** Creates the decoy slot with its own PIN. Returns an error string or null on success. */
    fun setupDecoy(pin: String): String? {
        if (hasDecoy()) return "Decoy vault already exists"
        if (!hasVault(VaultSlot.REAL)) return "Create your vault first"
        if (matchesPin(pin, VaultSlot.REAL)) return "Choose a PIN different from your vault PIN"
        // A fingerprint that opens the real vault defeats the purpose of the decoy.
        disableBiometric(VaultSlot.REAL)
        val key = createVault(pin, VaultSlot.DECOY)
        key.fill(0)
        return null
    }

    fun changeDecoyPin(currentPin: String, newPin: String): String? {
        if (!hasDecoy()) return "Decoy vault is not set up"
        if (matchesPin(newPin, VaultSlot.REAL)) return "Choose a different PIN"
        return changePin(currentPin, newPin, VaultSlot.DECOY)
    }

    fun removeDecoy() {
        wipeCredentials(VaultSlot.DECOY)
    }

    // ---------- Biometric: authentication-bound Keystore key ----------

    fun biometricEnrolled(slot: VaultSlot = VaultSlot.REAL): Boolean =
        prefs.getBoolean(k(slot, bioEnabledKey), false)

    /**
     * Prepares an encryption cipher backed by a per-use, biometric-bound Keystore key.
     * The returned Cipher must be passed to BiometricPrompt via CryptoObject before use.
     */
    fun prepareBiometricEnrollCipher(slot: VaultSlot = VaultSlot.REAL): Cipher {
        return try {
            initEnrollCipher(slot)
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteKeystoreEntry(slot.bioAlias)
            initEnrollCipher(slot)
        }
    }

    private fun initEnrollCipher(slot: VaultSlot): Cipher {
        val key = getOrCreateBiometricKey(slot)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher
    }

    fun finishBiometricEnroll(cipher: Cipher, dbKey: ByteArray, slot: VaultSlot = VaultSlot.REAL): Boolean {
        return try {
            val encrypted = cipher.doFinal(dbKey)
            val iv = cipher.iv
            prefs.edit()
                .putString(k(slot, bioIvKey), b64(iv))
                .putString(k(slot, bioWrappedKey), b64(encrypted))
                .putBoolean(k(slot, bioEnabledKey), true)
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
    fun prepareBiometricUnlockCipher(slot: VaultSlot): Cipher? {
        if (!biometricEnrolled(slot)) return null
        val iv = prefs.getString(k(slot, bioIvKey), null)?.let { unb64(it) } ?: run {
            disableBiometric(slot)
            return null
        }
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val secretKey = (ks.getEntry(slot.bioAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            if (secretKey == null) {
                disableBiometric(slot)
                return null
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            cipher
        } catch (_: Exception) {
            disableBiometric(slot)
            null
        }
    }

    fun finishBiometricUnlock(cipher: Cipher, slot: VaultSlot): ByteArray? {
        val wrapped = prefs.getString(k(slot, bioWrappedKey), null)?.let { unb64(it) } ?: return null
        return try {
            cipher.doFinal(wrapped)
        } catch (_: Exception) {
            disableBiometric(slot)
            null
        }
    }

    fun disableBiometric(slot: VaultSlot = VaultSlot.REAL) {
        prefs.edit()
            .putBoolean(k(slot, bioEnabledKey), false)
            .remove(k(slot, bioIvKey))
            .remove(k(slot, bioWrappedKey))
            .apply()
        deleteKeystoreEntry(slot.bioAlias)
    }

    private fun getOrCreateBiometricKey(slot: VaultSlot): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getEntry(slot.bioAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val useStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        return try {
            generateBiometricKey(slot, strongBox = useStrongBox)
        } catch (_: Exception) {
            if (useStrongBox) generateBiometricKey(slot, strongBox = false) else throw IllegalStateException("Biometric key unavailable")
        }
    }

    private fun generateBiometricKey(slot: VaultSlot, strongBox: Boolean): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            slot.bioAlias,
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
        val lockoutSeconds = LockoutPolicy.delaySeconds(failed)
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

    /** One-time migration of the old unencrypted lost-card IDs. */
    fun takeLegacyCompromised(): Set<String> {
        if (!prefs.contains(legacyCompromisedKey)) return emptySet()
        val ids = prefs.getStringSet(legacyCompromisedKey, null)?.toSet() ?: emptySet()
        prefs.edit().remove(legacyCompromisedKey).apply()
        return ids
    }

    /** Removes credentials for one slot. Does not delete the database file. */
    fun wipeCredentials(slot: VaultSlot) {
        val editor = prefs.edit()
        listOf(
            pinKdfKey, pinSaltKey, pinMemoryKey, pinIterationsKey, pinParallelismKey,
            pinIvKey, pinWrappedKey, bioEnabledKey, bioIvKey, bioWrappedKey
        ).forEach { editor.remove(k(slot, it)) }
        editor.apply()
        deleteKeystoreEntry(slot.bioAlias)
        if (slot == VaultSlot.REAL) deleteKeystoreEntry(LEGACY_KEY_ALIAS)
    }

    /** Wipes both slots and shared preferences (full vault reset). */
    fun wipeAllCredentials() {
        wipeCredentials(VaultSlot.REAL)
        wipeCredentials(VaultSlot.DECOY)
        prefs.edit()
            .remove(failedKey)
            .remove(lockoutUntilKey)
            .remove(lastBackupKey)
            .remove(legacyCompromisedKey)
            .remove(legacyPinHashKey)
            .remove(legacyDbKeyKey)
            .remove(legacyBiometricKey)
            .apply()
    }

    companion object {
        const val DEFAULT_PREFS = "cipherwallet_prefs"
        private const val LEGACY_KEY_ALIAS = "cipherwallet_master_key_v1"

        fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        fun unb64(value: String): ByteArray = Base64.getDecoder().decode(value)
    }
}
