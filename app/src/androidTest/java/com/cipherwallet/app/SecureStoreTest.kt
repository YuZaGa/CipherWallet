package com.cipherwallet.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SecureStoreTest {
    private lateinit var context: Context
    private lateinit var prefsName: String
    private lateinit var store: SecureStore

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        prefsName = "cipherwallet-test-prefs-${UUID.randomUUID()}"
        store = SecureStore(context, prefsName)
    }

    @After
    fun tearDown() {
        store.wipeAllCredentials()
        context.deleteSharedPreferences(prefsName)
    }

    @Test
    fun realAndDecoyVaultsUnlockIndependently() {
        val realKey = store.createVault("123456", VaultSlot.REAL)
        val first = store.unlockAnySlot("123456")
        assertNotNull(first)
        assertEquals(VaultSlot.REAL, first!!.slot)
        assertArrayEquals(realKey, first.key)

        assertNotNull("same PIN must be rejected for the decoy", store.setupDecoy("123456"))
        assertFalse(store.hasDecoy())

        assertNull(store.setupDecoy("654321"))
        assertTrue(store.hasDecoy())

        val realAgain = store.unlockAnySlot("123456")
        assertEquals(VaultSlot.REAL, realAgain!!.slot)
        val decoy = store.unlockAnySlot("654321")
        assertNotNull(decoy)
        assertEquals(VaultSlot.DECOY, decoy!!.slot)
        assertFalse(realKey.contentEquals(decoy.key))
        assertNull(store.unlockAnySlot("000000"))
    }

    @Test
    fun changingPinsCannotCollideAcrossVaults() {
        store.createVault("123456", VaultSlot.REAL)
        assertNull(store.setupDecoy("654321"))

        assertNotNull(store.changePin("123456", "654321", VaultSlot.REAL))
        assertNotNull(store.changeDecoyPin("654321", "123456"))

        assertNull(store.changePin("123456", "111222", VaultSlot.REAL))
        assertEquals(VaultSlot.REAL, store.unlockAnySlot("111222")!!.slot)
        assertEquals(VaultSlot.DECOY, store.unlockAnySlot("654321")!!.slot)
        assertNull(store.unlockAnySlot("123456"))
    }

    @Test
    fun legacyPbkdf2WrapIsUpgradedToArgon2OnUnlock() {
        val key = CredentialCrypto.newDatabaseKey()
        val salt = ByteArray(16) { 3 }
        val legacy = CredentialCrypto.wrapLegacyPbkdf2("123456", key, salt, iterations = 100_000)
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit()
            .putString("pin_salt", SecureStore.b64(legacy.salt))
            .putString("pin_iv", SecureStore.b64(legacy.iv))
            .putString("pin_wrapped_key", SecureStore.b64(legacy.wrapped))
            .putInt("pin_iterations", 100_000)
            .apply()
        assertFalse(prefs.contains("pin_kdf"))

        val unlocked = store.unlockWithPin("123456", VaultSlot.REAL)
        assertNotNull(unlocked)
        assertArrayEquals(key, unlocked)
        assertEquals(Kdf.ARGON2ID, prefs.getString("pin_kdf", null))
        assertEquals(Kdf.ARGON2_MEMORY_KIB, prefs.getInt("pin_memory_kib", 0))
        assertEquals(Kdf.ARGON2_ITERATIONS, prefs.getInt("pin_iterations", 0))
        assertEquals(Kdf.ARGON2_PARALLELISM, prefs.getInt("pin_parallelism", 0))

        val second = store.unlockWithPin("123456", VaultSlot.REAL)
        assertNotNull(second)
        assertArrayEquals(key, second)
        assertNull(store.unlockWithPin("654321", VaultSlot.REAL))
    }

    @Test
    fun wipeAllRemovesBothSlots() {
        store.createVault("123456", VaultSlot.REAL)
        assertNull(store.setupDecoy("654321"))
        assertTrue(store.hasVault(VaultSlot.REAL))
        assertTrue(store.hasDecoy())

        store.wipeAllCredentials()
        assertFalse(store.hasVault(VaultSlot.REAL))
        assertFalse(store.hasDecoy())
        assertNull(store.unlockAnySlot("123456"))
        assertNull(store.unlockAnySlot("654321"))
    }
}
