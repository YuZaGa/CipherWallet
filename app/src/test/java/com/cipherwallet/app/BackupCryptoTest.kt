package com.cipherwallet.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {
    private val password = "correct horse battery" // 20 chars

    private fun sampleItems(): List<VaultItem> = listOf(
        VaultItem(
            id = "card-1",
            type = "card",
            category = "CARD",
            title = "Test Card",
            network = "VISA",
            number = "4242424242424242",
            holder = "TEST USER",
            expiry = "09/28",
            cvv = "123",
            pin = "4582",
            bank = "Test Bank",
            phone = "+1 800 555 0100",
            lost = true,
            paid = true,
            notes = "Some notes",
            address = "1 Main St",
            createdAt = 1000L
        ),
        VaultItem(
            id = "note-1",
            type = "record",
            category = "NOTE",
            title = "Safe code",
            fields = listOf(
                VaultField("Code", "48-19-27", "SECRET"),
                VaultField("Note", "Line one\nLine two", "MULTILINE")
            ),
            notes = "Rotate yearly",
            createdAt = 2000L
        )
    )

    @Test
    fun argon2BackupRoundTripPreservesEverythingIncludingLostFlag() {
        val encrypted = BackupCrypto.encrypt(password, sampleItems())
        val envelope = JSONObject(String(encrypted, Charsets.UTF_8))
        assertEquals(3, envelope.getInt("version"))
        assertEquals("Argon2id", envelope.getString("kdf"))
        assertFalse(String(encrypted, Charsets.UTF_8).contains("4242424242424242"))
        assertFalse(String(encrypted, Charsets.UTF_8).contains("Safe code"))

        val decrypted = BackupCrypto.decrypt(encrypted, password)
        assertNotNull(decrypted)
        assertEquals(2, decrypted!!.size)
        val card = decrypted.first { it.id == "card-1" }
        assertEquals("4242424242424242", card.number)
        assertEquals("123", card.cvv)
        assertEquals("4582", card.pin)
        assertTrue(card.lost)
        assertTrue(card.paid)
        val note = decrypted.first { it.id == "note-1" }
        assertEquals(2, note.fields.size)
        assertEquals("SECRET", note.fields[0].type)
        assertEquals("Line one\nLine two", note.fields[1].value)
    }

    @Test
    fun wrongPasswordReturnsNull() {
        val encrypted = BackupCrypto.encrypt(password, sampleItems())
        assertNull(BackupCrypto.decrypt(encrypted, "incorrect horse battery"))
    }

    @Test
    fun tamperedCiphertextReturnsNull() {
        val encrypted = BackupCrypto.encrypt(password, sampleItems())
        val envelope = JSONObject(String(encrypted, Charsets.UTF_8))
        val cipherBytes = SecureStore.unb64(envelope.getString("ciphertext"))
        cipherBytes[0] = (cipherBytes[0].toInt() xor 0x01).toByte()
        envelope.put("ciphertext", SecureStore.b64(cipherBytes))
        assertNull(BackupCrypto.decrypt(envelope.toString().toByteArray(Charsets.UTF_8), password))
    }

    @Test
    fun tamperedKdfParamsAreRejected() {
        val encrypted = BackupCrypto.encrypt(password, sampleItems())
        val envelope = JSONObject(String(encrypted, Charsets.UTF_8))
        envelope.put("iterations", 1) // authenticated as AAD, so GCM must reject
        assertNull(BackupCrypto.decrypt(envelope.toString().toByteArray(Charsets.UTF_8), password))

        val envelope2 = JSONObject(String(encrypted, Charsets.UTF_8))
        envelope2.put("memoryKiB", 1) // outside allowed bounds
        assertNull(BackupCrypto.decrypt(envelope2.toString().toByteArray(Charsets.UTF_8), password))
    }

    @Test
    fun tamperedVersionOrFormatIsRejected() {
        val encrypted = BackupCrypto.encrypt(password, sampleItems())
        val env1 = JSONObject(String(encrypted, Charsets.UTF_8)).put("version", 2)
        assertNull(BackupCrypto.decrypt(env1.toString().toByteArray(Charsets.UTF_8), password))
        val env2 = JSONObject(String(encrypted, Charsets.UTF_8)).put("format", "other")
        assertNull(BackupCrypto.decrypt(env2.toString().toByteArray(Charsets.UTF_8), password))
        val env3 = JSONObject(String(encrypted, Charsets.UTF_8)).put("kdf", "PBKDF2WithHmacSHA256")
        assertNull(BackupCrypto.decrypt(env3.toString().toByteArray(Charsets.UTF_8), password))
    }

    @Test
    fun legacyVersion2BackupsStillDecrypt() {
        val legacy = BackupCrypto.encryptLegacyV2ForTest(password, sampleItems(), iterations = 100_000)
        val decrypted = BackupCrypto.decrypt(legacy, password)
        assertNotNull(decrypted)
        assertEquals(2, decrypted!!.size)
        assertEquals("Test Card", decrypted.first { it.id == "card-1" }.title)
        assertNull(BackupCrypto.decrypt(legacy, "wrong password!!"))
    }

    @Test
    fun shortBackupPasswordsAreRejected() {
        assertNotNull(BackupCrypto.passwordProblem("short"))
        assertNotNull(BackupCrypto.passwordProblem(""))
        assertNull(BackupCrypto.passwordProblem(password))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.encrypt("short", sampleItems())
        }
    }

    @Test
    fun malformedOrOversizedInputReturnsNull() {
        assertNull(BackupCrypto.decrypt(ByteArray(0), password))
        assertNull(BackupCrypto.decrypt("not json".toByteArray(), password))
        assertNull(BackupCrypto.decrypt(ByteArray(BackupCrypto.MAX_BACKUP_BYTES + 1), password))
        val encrypted = BackupCrypto.encrypt(password, emptyList())
        val envelope = JSONObject(String(encrypted, Charsets.UTF_8))
        assertNull(BackupCrypto.decrypt(envelope.put("salt", "AAAA").toString().toByteArray(), password))
        assertNull(BackupCrypto.decrypt(envelope.put("salt", SecureStore.b64(ByteArray(16))).toString().toByteArray(), password))
    }

    @Test
    fun emptyVaultRoundTrips() {
        val encrypted = BackupCrypto.encrypt(password, emptyList())
        val decrypted = BackupCrypto.decrypt(encrypted, password)
        assertNotNull(decrypted)
        assertTrue(decrypted!!.isEmpty())
    }
}
