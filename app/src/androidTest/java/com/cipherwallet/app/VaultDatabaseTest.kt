package com.cipherwallet.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class VaultDatabaseTest {
    private lateinit var context: Context
    private lateinit var dbName: String

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        dbName = "cipherwallet-test-${UUID.randomUUID()}.db"
        VaultDatabase.deleteFiles(context, dbName)
    }

    @After
    fun tearDown() {
        VaultDatabase.deleteFiles(context, dbName)
    }

    @Test
    fun databaseIsEncryptedOnDiskAndFailsClosedWithWrongKey() {
        val key = CredentialCrypto.newDatabaseKey()
        val marker = "UNIQUE-PLAINTEXT-MARKER-${UUID.randomUUID()}"
        val db = VaultDatabase(context)
        db.open(key, dbName)
        val version = db.cipherVersion
        assertNotNull("cipher_version should be reported", version)
        assertTrue("expected SQLCipher version, got $version", version!!.startsWith("4."))
        db.upsert(
            VaultItem(
                id = "item-1",
                type = "card",
                category = "CARD",
                title = marker,
                number = "4242424242424242",
                cvv = "123",
                createdAt = 1L
            )
        )
        db.close()

        val dbFile = context.getDatabasePath(dbName)
        assertTrue("database file should exist", dbFile.exists())
        val bytes = dbFile.readBytes()
        assertTrue("database file should not be empty", bytes.size >= 16)
        val header = String(bytes.copyOfRange(0, 16), Charsets.US_ASCII)
        assertFalse(
            "database must not start with a plaintext SQLite header",
            header.startsWith(VaultDatabase.SQLITE_PLAINTEXT_HEADER)
        )

        // No file belonging to this database (main, WAL, shm, journal) should contain plaintext data.
        val parent = dbFile.parentFile
        val companions: Array<File> = parent?.listFiles()?.filter { it.name.startsWith(dbName) }?.toTypedArray() ?: emptyArray()
        companions.forEach { file ->
            val raw = String(file.readBytes(), Charsets.ISO_8859_1)
            assertFalse("plaintext marker leaked in ${file.name}", raw.contains(marker))
            assertFalse("card number leaked in ${file.name}", raw.contains("4242424242424242"))
        }

        // Opening with the wrong key must fail instead of silently creating/reading a plaintext DB.
        val wrongKey = CredentialCrypto.newDatabaseKey()
        val wrongDb = VaultDatabase(context)
        try {
            wrongDb.open(wrongKey, dbName)
            fail("opening the encrypted database with the wrong key should throw")
        } catch (_: Exception) {
            // expected
        } finally {
            wrongDb.close()
        }

        // Correct key reopens and returns the stored item.
        val reopened = VaultDatabase(context)
        reopened.open(key, dbName)
        val items = reopened.listItems()
        assertEquals(1, items.size)
        assertEquals(marker, items[0].title)
        assertTrue(reopened.cipherVersion.orEmpty().isNotEmpty())
        reopened.close()
    }

    @Test
    fun failClosedWhenPlaintextFileAlreadyExists() {
        // Write a plaintext SQLite header directly where the encrypted database would live.
        val file = context.getDatabasePath(dbName)
        file.parentFile?.mkdirs()
        file.writeBytes("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(100))
        val db = VaultDatabase(context)
        try {
            db.open(CredentialCrypto.newDatabaseKey(), dbName)
            fail("opening a pre-existing plaintext SQLite file should fail closed")
        } catch (e: Exception) {
            // Expected: either SQLCipher rejects the file or our header check does. It must not open.
            assertTrue(e is DatabaseSecurityException || e.message.orEmpty().isNotEmpty())
        } finally {
            db.close()
        }
    }
}
