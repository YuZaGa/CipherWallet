package com.cipherwallet.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.crypto.Cipher

sealed class Screen {
    data object Setup : Screen()
    data object Unlock : Screen()
    data object Vault : Screen()
    data class Detail(val id: String) : Screen()
    data object Add : Screen()
    data object Backup : Screen()
    data object Emergency : Screen()
    data object Settings : Screen()
}

class VaultViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureStore(app)
    private val database = VaultDatabase(app)

    var screen by mutableStateOf(if (store.hasVault()) Screen.Unlock else Screen.Setup)
        private set
    var items by mutableStateOf<List<VaultItem>>(emptyList())
        private set
    var selectedId by mutableStateOf<String?>(null)
        private set
    var biometricEnabled by mutableStateOf(store.biometricEnrolled())
        private set
    var autoLock by mutableStateOf(store.autoLock)
        private set
    var lastBackup by mutableStateOf(store.lastBackup)
        private set
    var compromised by mutableStateOf(store.compromised)
        private set
    var toastMessage by mutableStateOf<String?>(null)
        private set
    var authError by mutableStateOf<String?>(null)
        private set
    var lockoutUntil by mutableStateOf(store.lockoutUntil())
        private set
    var dbOpen by mutableStateOf(false)
        private set

    private var backupReturn: Screen = Screen.Vault
    private var dbKey: ByteArray? = null
    var pickerOpen: Boolean = false

    init {
        // If a vault from the earlier prototype exists, discard its weaker credential format on upgrade.
        val migrated = store.migrateLegacyIfNeeded()
        if (migrated) {
            database.deleteDatabaseFiles(app)
        }
        screen = if (store.hasVault()) Screen.Unlock else Screen.Setup
        biometricEnabled = store.biometricEnrolled()
        lockoutUntil = store.lockoutUntil()
    }

    fun showMessage(message: String) {
        toastMessage = message
    }

    fun consumeMessage(message: String) {
        if (toastMessage == message) toastMessage = null
    }

    fun clearAuthError() {
        authError = null
    }

    fun lockoutRemainingSeconds(): Long {
        val remaining = lockoutUntil - System.currentTimeMillis()
        if (remaining <= 0L) return 0L
        return (remaining + 999L) / 1000L
    }

    suspend fun createVault(pin: String): Boolean {
        if (!Regex("^\\d{6}$").matches(pin)) {
            showMessage("Use a 6-digit PIN")
            return false
        }
        return try {
            val (key, list) = withContext(Dispatchers.IO) {
                val newKey = store.createVault(pin)
                database.open(newKey)
                if (!store.demoSeeded) {
                    database.replaceAll(demoItems())
                    store.demoSeeded = true
                }
                newKey to database.listItems()
            }
            dbKey?.fill(0)
            dbKey = key
            dbOpen = true
            lockoutUntil = 0L
            authError = null
            items = list
            screen = Screen.Vault
            showMessage("Your vault is ready")
            true
        } catch (e: Exception) {
            showMessage("Couldn't create the vault. Please try again.")
            false
        }
    }

    suspend fun unlockWithPin(pin: String): Boolean {
        val lockedFor = lockoutRemainingSeconds()
        if (lockedFor > 0L) {
            authError = "Too many attempts. Try again in ${lockedFor}s."
            return false
        }
        if (!Regex("^\\d{6}$").matches(pin)) {
            authError = "Enter your 6-digit PIN."
            return false
        }
        val key = withContext(Dispatchers.IO) { store.unlockWithPin(pin) }
        if (key == null) {
            val (failed, lockoutSeconds) = withContext(Dispatchers.IO) { store.recordFailedAttempt() }
            lockoutUntil = store.lockoutUntil()
            authError = if (lockoutSeconds > 0L) {
                "Too many attempts. Try again in ${lockoutSeconds}s."
            } else {
                "Incorrect PIN. ${(5 - failed).coerceAtLeast(1)} attempt(s) left."
            }
            return false
        }
        withContext(Dispatchers.IO) { store.resetAttempts() }
        lockoutUntil = 0L
        authError = null
        return openVault(key)
    }

    private suspend fun openVault(key: ByteArray): Boolean {
        return try {
            val list = withContext(Dispatchers.IO) {
                database.open(key)
                database.listItems()
            }
            dbKey?.fill(0)
            dbKey = key
            dbOpen = true
            items = list
            screen = Screen.Vault
            showMessage("Vault unlocked")
            true
        } catch (e: Exception) {
            key.fill(0)
            showMessage("Couldn't unlock the vault. Please try again.")
            false
        }
    }

    fun lock() {
        if (screen == Screen.Unlock || screen == Screen.Setup) return
        database.close()
        dbKey?.fill(0)
        dbKey = null
        dbOpen = false
        items = emptyList()
        selectedId = null
        screen = Screen.Unlock
        showMessage("Vault locked")
    }

    fun isUnlocked(): Boolean = dbOpen && screen != Screen.Unlock && screen != Screen.Setup

    fun autoLockMillis(): Long = when (autoLock) {
        "15S" -> 15_000L
        "30S" -> 30_000L
        "1M" -> 60_000L
        "5M" -> 300_000L
        else -> 30_000L
    }

    // ---------- Biometric (biometric-bound Keystore key) ----------

    fun prepareBiometricEnrollmentCipher(): Cipher? {
        return try {
            store.prepareBiometricEnrollCipher()
        } catch (_: Exception) {
            null
        }
    }

    fun completeBiometricEnrollment(cipher: Cipher): Boolean {
        val key = dbKey ?: return false
        val ok = store.finishBiometricEnroll(cipher, key)
        if (ok) {
            biometricEnabled = true
            showMessage("Biometric unlock is on")
        } else {
            showMessage("Couldn't set up biometric unlock")
        }
        return ok
    }

    fun disableBiometric() {
        store.disableBiometric()
        biometricEnabled = false
        showMessage("Biometric unlock is off")
    }

    fun prepareBiometricUnlockCipher(): Cipher? {
        val cipher = try {
            store.prepareBiometricUnlockCipher()
        } catch (_: Exception) {
            null
        }
        if (cipher == null) {
            biometricEnabled = store.biometricEnrolled()
        }
        return cipher
    }

    suspend fun unlockWithBiometric(cipher: Cipher): Boolean {
        val key = withContext(Dispatchers.IO) { store.finishBiometricUnlock(cipher) }
        if (key == null) {
            biometricEnabled = store.biometricEnrolled()
            showMessage("Biometric unlock needs to be set up again. Use your PIN.")
            return false
        }
        withContext(Dispatchers.IO) { store.resetAttempts() }
        lockoutUntil = 0L
        authError = null
        return openVault(key)
    }

    // ---------- Settings ----------

    fun changeAutoLock(value: String) {
        autoLock = value
        store.autoLock = value
        showMessage("Auto-lock set to $value")
    }

    suspend fun changePin(currentPin: String, newPin: String): String? {
        if (!Regex("^\\d{6}$").matches(newPin)) return "Use a 6-digit PIN"
        val error = withContext(Dispatchers.IO) { store.changePin(currentPin, newPin) }
        if (error == null) {
            lockoutUntil = 0L
            authError = null
        }
        return error
    }

    // ---------- Navigation ----------

    fun openVaultTab() {
        screen = Screen.Vault
    }

    fun openEmergencyTab() {
        screen = Screen.Emergency
    }

    fun openSettingsTab() {
        screen = Screen.Settings
    }

    fun openDetail(id: String) {
        selectedId = id
        screen = Screen.Detail(id)
    }

    fun openAdd() {
        screen = Screen.Add
    }

    fun backToVault() {
        screen = Screen.Vault
    }

    fun openBackup() {
        if (screen != Screen.Backup) {
            backupReturn = if (screen == Screen.Settings) Screen.Settings else Screen.Vault
        }
        screen = Screen.Backup
    }

    fun leaveBackup() {
        screen = backupReturn
    }

    // ---------- Vault CRUD ----------

    fun addItem(item: VaultItem) {
        val withId = if (item.id.isBlank()) item.copy(id = UUID.randomUUID().toString()) else item
        database.upsert(withId)
        items = database.listItems()
        screen = Screen.Vault
        showMessage("Saved to vault")
    }

    fun markPaid(id: String) {
        val item = items.find { it.id == id } ?: return
        val updated = item.copy(paid = true)
        database.upsert(updated)
        items = items.map { if (it.id == id) updated else it }
        showMessage("Marked as paid")
    }

    fun deleteItem(id: String) {
        database.delete(id)
        items = database.listItems()
        selectedId = items.firstOrNull()?.id
        screen = Screen.Vault
        showMessage("Item deleted")
    }

    fun toggleCompromised(id: String) {
        val next = if (compromised.contains(id)) compromised - id else compromised + id
        compromised = next
        store.compromised = next
        showMessage(if (next.contains(id)) "Marked as lost" else "Card restored")
    }

    // ---------- Backup ----------

    suspend fun createBackupBytes(password: String): ByteArray? {
        return withContext(Dispatchers.IO) {
            try {
                BackupCrypto.encrypt(password, items)
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun validateBackup(bytes: ByteArray, password: String): Boolean {
        return withContext(Dispatchers.IO) { BackupCrypto.decrypt(bytes, password) != null }
    }

    suspend fun restoreBackupBytes(bytes: ByteArray, password: String): Boolean {
        val restored = withContext(Dispatchers.IO) { BackupCrypto.decrypt(bytes, password) } ?: return false
        if (!dbOpen) return false
        return try {
            val list = withContext(Dispatchers.IO) {
                database.replaceAll(restored)
                database.listItems()
            }
            items = list
            selectedId = list.firstOrNull()?.id
            true
        } catch (_: Exception) {
            false
        }
    }

    fun recordBackup(label: String) {
        lastBackup = label
        store.lastBackup = label
    }

    // ---------- Wipe ----------

    fun wipeVault() {
        database.deleteDatabaseFiles(getApplication())
        dbKey?.fill(0)
        dbKey = null
        dbOpen = false
        store.wipeCredentials()
        items = emptyList()
        selectedId = null
        compromised = emptySet()
        lastBackup = null
        biometricEnabled = false
        lockoutUntil = 0L
        authError = null
        screen = Screen.Setup
        showMessage("Vault wiped. Set up a new PIN.")
    }
}
