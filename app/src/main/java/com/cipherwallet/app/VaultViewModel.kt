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
    data class Add(val editId: String? = null) : Screen()
    data object Backup : Screen()
    data object Emergency : Screen()
    data object Settings : Screen()
}

class VaultViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureStore(app)
    private val database = VaultDatabase(app)

    var screen by mutableStateOf(if (store.hasVault(VaultSlot.REAL)) Screen.Unlock else Screen.Setup)
        private set
    var items by mutableStateOf<List<VaultItem>>(emptyList())
        private set
    var selectedId by mutableStateOf<String?>(null)
        private set
    var activeSlot by mutableStateOf(VaultSlot.REAL)
        private set
    var hasDecoy by mutableStateOf(store.hasDecoy())
        private set
    var biometricEnabled by mutableStateOf(false)
        private set
    var autoLock by mutableStateOf(store.autoLock)
        private set
    var lastBackup by mutableStateOf(store.lastBackup)
        private set
    var toastMessage by mutableStateOf<String?>(null)
        private set
    var authError by mutableStateOf<String?>(null)
        private set
    var lockoutUntil by mutableStateOf(store.lockoutUntil())
        private set
    var dbOpen by mutableStateOf(false)
        private set

    /** Lost-card IDs are stored per item (encrypted) rather than in plain preferences. */
    val compromised: Set<String>
        get() = items.filter { it.lost }.map { it.id }.toSet()

    private var backupReturn: Screen = Screen.Vault
    private var dbKey: ByteArray? = null
    private var pendingBiometricSlot: VaultSlot? = null
    var pickerOpen: Boolean = false

    init {
        // If a vault from the earlier prototype exists, discard its weaker credential format on upgrade.
        val migrated = store.migrateLegacyIfNeeded()
        if (migrated) {
            VaultDatabase.deleteFiles(app, VaultSlot.REAL.dbName)
            VaultDatabase.deleteFiles(app, VaultSlot.DECOY.dbName)
        }
        screen = if (store.hasVault(VaultSlot.REAL)) Screen.Unlock else Screen.Setup
        hasDecoy = store.hasDecoy()
        lockoutUntil = store.lockoutUntil()
        syncBiometricFlag()
    }

    private fun syncBiometricFlag() {
        biometricEnabled = biometricSlot()?.let { store.biometricEnrolled(it) } ?: false
    }

    /**
     * Which slot fingerprint unlock refers to. Once a decoy exists, the real vault cannot use
     * biometrics (a forced fingerprint would otherwise open the real vault); the decoy may.
     */
    private fun biometricSlot(): VaultSlot? {
        val unlocked = dbOpen && screen != Screen.Unlock && screen != Screen.Setup
        return if (unlocked) {
            if (activeSlot == VaultSlot.REAL && store.hasDecoy()) null else activeSlot
        } else {
            when {
                store.hasDecoy() && store.biometricEnrolled(VaultSlot.DECOY) -> VaultSlot.DECOY
                !store.hasDecoy() && store.biometricEnrolled(VaultSlot.REAL) -> VaultSlot.REAL
                else -> null
            }
        }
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
            val key = withContext(Dispatchers.IO) {
                val newKey = store.createVault(pin, VaultSlot.REAL)
                try {
                    database.open(newKey, VaultSlot.REAL.dbName)
                } catch (e: Exception) {
                    newKey.fill(0)
                    store.wipeCredentials(VaultSlot.REAL)
                    VaultDatabase.deleteFiles(getApplication(), VaultSlot.REAL.dbName)
                    throw e
                }
                database.listItems()
                newKey
            }
            dbKey?.fill(0)
            dbKey = key
            dbOpen = true
            activeSlot = VaultSlot.REAL
            hasDecoy = store.hasDecoy()
            lockoutUntil = 0L
            authError = null
            items = emptyList()
            screen = Screen.Vault
            syncBiometricFlag()
            showMessage("Your vault is ready")
            true
        } catch (_: DatabaseSecurityException) {
            showMessage("Couldn't create the vault: encryption check failed")
            false
        } catch (_: Exception) {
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
        val result = withContext(Dispatchers.IO) { store.unlockAnySlot(pin) }
        if (result == null) {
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
        return openVault(result.slot, result.key)
    }

    private suspend fun openVault(slot: VaultSlot, key: ByteArray): Boolean {
        return try {
            val list = withContext(Dispatchers.IO) {
                database.open(key, slot.dbName)
                applyLegacyLost(slot, database.listItems())
            }
            dbKey?.fill(0)
            dbKey = key
            dbOpen = true
            activeSlot = slot
            hasDecoy = store.hasDecoy()
            items = list
            screen = Screen.Vault
            syncBiometricFlag()
            showMessage("Vault unlocked")
            true
        } catch (_: DatabaseSecurityException) {
            key.fill(0)
            database.close()
            showMessage("Vault refused to open: encryption check failed")
            false
        } catch (_: Exception) {
            key.fill(0)
            database.close()
            showMessage("Couldn't unlock the vault. Please try again.")
            false
        }
    }

    private fun applyLegacyLost(slot: VaultSlot, list: List<VaultItem>): List<VaultItem> {
        if (slot != VaultSlot.REAL) return list
        val legacy = store.takeLegacyCompromised()
        if (legacy.isEmpty()) return list
        val updated = list.map { item ->
            if (item.id in legacy && !item.lost) item.copy(lost = true) else item
        }
        updated.filter { it.id in legacy && it.lost }.forEach { database.upsert(it) }
        return updated
    }

    fun lock() {
        if (screen == Screen.Unlock || screen == Screen.Setup) return
        database.close()
        dbKey?.fill(0)
        dbKey = null
        dbOpen = false
        items = emptyList()
        selectedId = null
        activeSlot = VaultSlot.REAL
        pendingBiometricSlot = null
        SensitiveClipboard.clearNow(getApplication())
        screen = Screen.Unlock
        syncBiometricFlag()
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
        val slot = biometricSlot() ?: return null
        return try {
            store.prepareBiometricEnrollCipher(slot)
        } catch (_: Exception) {
            null
        }
    }

    fun completeBiometricEnrollment(cipher: Cipher): Boolean {
        val slot = biometricSlot() ?: return false
        val key = dbKey ?: return false
        val ok = store.finishBiometricEnroll(cipher, key, slot)
        syncBiometricFlag()
        showMessage(if (ok) "Biometric unlock is on" else "Couldn't set up biometric unlock")
        return ok
    }

    fun disableBiometric() {
        val slot = biometricSlot() ?: activeSlot
        store.disableBiometric(slot)
        syncBiometricFlag()
        showMessage("Biometric unlock is off")
    }

    fun prepareBiometricUnlockCipher(): Cipher? {
        val slot = biometricSlot()
        if (slot == null) {
            pendingBiometricSlot = null
            syncBiometricFlag()
            return null
        }
        pendingBiometricSlot = slot
        val cipher = try {
            store.prepareBiometricUnlockCipher(slot)
        } catch (_: Exception) {
            null
        }
        if (cipher == null) {
            pendingBiometricSlot = null
            syncBiometricFlag()
        }
        return cipher
    }

    suspend fun unlockWithBiometric(cipher: Cipher): Boolean {
        val slot = pendingBiometricSlot
        pendingBiometricSlot = null
        if (slot == null) {
            syncBiometricFlag()
            return false
        }
        val key = withContext(Dispatchers.IO) { store.finishBiometricUnlock(cipher, slot) }
        if (key == null) {
            syncBiometricFlag()
            showMessage("Biometric unlock needs to be set up again. Use your PIN.")
            return false
        }
        withContext(Dispatchers.IO) { store.resetAttempts() }
        lockoutUntil = 0L
        authError = null
        return openVault(slot, key)
    }

    // ---------- Decoy vault ----------

    suspend fun setupDecoyVault(pin: String): String? {
        if (activeSlot != VaultSlot.REAL) return "Unavailable"
        if (!Regex("^\\d{6}$").matches(pin)) return "Use a 6-digit PIN"
        val error = withContext(Dispatchers.IO) {
            val result = store.setupDecoy(pin)
            if (result == null) {
                VaultDatabase.deleteFiles(getApplication(), VaultSlot.DECOY.dbName)
            }
            result
        }
        if (error == null) {
            hasDecoy = true
            syncBiometricFlag()
            showMessage("Decoy vault ready")
        }
        return error
    }

    suspend fun changeDecoyPin(currentPin: String, newPin: String): String? {
        if (activeSlot != VaultSlot.REAL || !hasDecoy) return "Decoy vault is not set up"
        if (!Regex("^\\d{6}$").matches(newPin)) return "Use a 6-digit PIN"
        return withContext(Dispatchers.IO) { store.changeDecoyPin(currentPin, newPin) }
    }

    suspend fun removeDecoyVault() {
        withContext(Dispatchers.IO) {
            VaultDatabase.deleteFiles(getApplication(), VaultSlot.DECOY.dbName)
            store.removeDecoy()
        }
        hasDecoy = false
        syncBiometricFlag()
        showMessage("Decoy vault removed")
    }

    // ---------- Settings ----------

    fun changeAutoLock(value: String) {
        autoLock = value
        store.autoLock = value
        showMessage("Auto-lock set to $value")
    }

    suspend fun changePin(currentPin: String, newPin: String): String? {
        if (!Regex("^\\d{6}$").matches(newPin)) return "Use a 6-digit PIN"
        val other = if (activeSlot == VaultSlot.REAL) VaultSlot.DECOY else VaultSlot.REAL
        val error = withContext(Dispatchers.IO) {
            if (store.hasVault(other) && store.matchesPin(newPin, other)) {
                "Choose a different PIN"
            } else {
                store.changePin(currentPin, newPin, activeSlot)
            }
        }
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
        screen = Screen.Add(null)
    }

    fun openEdit(id: String) {
        screen = Screen.Add(id)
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

    fun saveItem(item: VaultItem, editing: Boolean) {
        val withId = if (item.id.isBlank()) item.copy(id = UUID.randomUUID().toString()) else item
        database.upsert(withId)
        items = database.listItems()
        screen = Screen.Vault
        showMessage(if (editing) "Item updated" else "Saved to vault")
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
        val item = items.find { it.id == id } ?: return
        val updated = item.copy(lost = !item.lost)
        database.upsert(updated)
        items = items.map { if (it.id == id) updated else it }
        showMessage(if (updated.lost) "Marked as lost" else "Card restored")
    }

    // ---------- Backup ----------

    suspend fun createBackupBytes(password: String): ByteArray? {
        if (BackupCrypto.passwordProblem(password) != null) return null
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
        val app = getApplication<Application>()
        val wipingDecoy = activeSlot == VaultSlot.DECOY && store.hasVault(VaultSlot.DECOY)
        database.close()
        dbKey?.fill(0)
        dbKey = null
        dbOpen = false
        pendingBiometricSlot = null
        SensitiveClipboard.clearNow(app)
        items = emptyList()
        selectedId = null
        authError = null
        if (wipingDecoy) {
            // From inside the decoy, wiping only destroys the decoy.
            VaultDatabase.deleteFiles(app, VaultSlot.DECOY.dbName)
            store.wipeCredentials(VaultSlot.DECOY)
            hasDecoy = false
            activeSlot = VaultSlot.REAL
            lockoutUntil = store.lockoutUntil()
            screen = if (store.hasVault(VaultSlot.REAL)) Screen.Unlock else Screen.Setup
            syncBiometricFlag()
            showMessage("Vault wiped")
        } else {
            VaultDatabase.deleteFiles(app, VaultSlot.REAL.dbName)
            VaultDatabase.deleteFiles(app, VaultSlot.DECOY.dbName)
            store.wipeAllCredentials()
            hasDecoy = false
            lastBackup = null
            activeSlot = VaultSlot.REAL
            lockoutUntil = 0L
            screen = Screen.Setup
            syncBiometricFlag()
            showMessage("Vault wiped. Set up a new PIN.")
        }
    }
}
