package com.cipherwallet.app

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream

class DatabaseSecurityException(message: String) : IllegalStateException(message)

class VaultDatabase(context: Context) {
    private val appContext = context.applicationContext
    private var helper: SupportSQLiteOpenHelper? = null
    private var db: SupportSQLiteDatabase? = null
    var cipherVersion: String? = null
        private set

    fun open(passphrase: ByteArray, dbName: String) {
        close()
        System.loadLibrary("sqlcipher")
        // SQLCipher clears the passphrase array it is given; pass a copy so the caller keeps its key
        // (biometric enrollment wraps the same in-memory DB key while the vault is unlocked).
        val factory = SupportOpenHelperFactory(passphrase.copyOf())
        val callback = object : SupportSQLiteOpenHelper.Callback(DB_VERSION) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_TABLE)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                // Schema version 1 is the initial format; future migrations go here.
            }
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(appContext)
            .name(dbName)
            .callback(callback)
            .build()
        val newHelper = factory.create(config)
        try {
            val writable = newHelper.writableDatabase
            writable.execSQL(CREATE_TABLE)
            verifyEncrypted(writable, dbName)
            helper = newHelper
            db = writable
        } catch (e: Exception) {
            try {
                newHelper.close()
            } catch (_: Exception) {
            }
            cipherVersion = null
            throw e
        }
    }

    /**
     * Fail closed: refuse to use the database unless SQLCipher reports itself active and the file
     * on disk is not a plaintext SQLite database.
     */
    private fun verifyEncrypted(database: SupportSQLiteDatabase, dbName: String) {
        val version = try {
            database.query("PRAGMA cipher_version").use { cursor ->
                if (cursor.moveToFirst() && cursor.columnCount > 0) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }?.trim().orEmpty()
        if (version.isEmpty()) {
            throw DatabaseSecurityException("SQLCipher is not active")
        }
        cipherVersion = version

        // Make sure buffered pages (including the header) are on disk before inspecting the file.
        try {
            database.query("PRAGMA wal_checkpoint(FULL)").use { }
        } catch (_: Exception) {
        }

        val file = appContext.getDatabasePath(dbName)
        if (!file.exists() || file.length() < SQLITE_HEADER_SIZE) {
            throw DatabaseSecurityException("Encrypted database file was not created")
        }
        val header = ByteArray(SQLITE_HEADER_SIZE)
        FileInputStream(file).use { input ->
            var read = 0
            while (read < header.size) {
                val n = input.read(header, read, header.size - read)
                if (n <= 0) break
                read += n
            }
        }
        if (String(header, Charsets.US_ASCII).startsWith(SQLITE_PLAINTEXT_HEADER)) {
            throw DatabaseSecurityException("Database file is plaintext SQLite")
        }
    }

    fun close() {
        try {
            helper?.close()
        } catch (_: Exception) {
        }
        helper = null
        db = null
        cipherVersion = null
    }

    fun listItems(): List<VaultItem> {
        val database = db ?: return emptyList()
        val result = mutableListOf<VaultItem>()
        database.query("SELECT data FROM vault_items ORDER BY created_at DESC").use { cursor ->
            while (cursor.moveToNext()) {
                try {
                    result.add(VaultItem.fromJson(JSONObject(cursor.getString(0))))
                } catch (_: Exception) {
                }
            }
        }
        return result
    }

    fun upsert(item: VaultItem) {
        db?.execSQL(
            "INSERT OR REPLACE INTO vault_items (id, data, created_at) VALUES (?, ?, ?)",
            arrayOf<Any>(item.id, item.toJson().toString(), item.createdAt)
        )
    }

    fun delete(id: String) {
        db?.execSQL("DELETE FROM vault_items WHERE id = ?", arrayOf<Any>(id))
    }

    fun replaceAll(items: List<VaultItem>) {
        val database = db ?: return
        database.beginTransaction()
        try {
            database.execSQL("DELETE FROM vault_items")
            items.forEach { item ->
                database.execSQL(
                    "INSERT OR REPLACE INTO vault_items (id, data, created_at) VALUES (?, ?, ?)",
                    arrayOf<Any>(item.id, item.toJson().toString(), item.createdAt)
                )
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    companion object {
        const val DB_VERSION = 1
        const val SQLITE_PLAINTEXT_HEADER = "SQLite format 3"
        private const val SQLITE_HEADER_SIZE = 16
        private const val CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS vault_items (" +
                "id TEXT PRIMARY KEY NOT NULL, data TEXT NOT NULL, created_at INTEGER NOT NULL)"

        /** Deletes the database file and any SQLite journal/WAL companions. */
        fun deleteFiles(context: Context, dbName: String) {
            val appContext = context.applicationContext
            try {
                appContext.deleteDatabase(dbName)
            } catch (_: Exception) {
            }
            val file = appContext.getDatabasePath(dbName)
            val dir = file.parentFile
            try {
                dir?.listFiles()?.forEach { f: File ->
                    if (f.name.startsWith(dbName)) {
                        try {
                            f.delete()
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}
