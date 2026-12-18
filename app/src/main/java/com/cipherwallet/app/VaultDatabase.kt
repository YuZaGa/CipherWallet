package com.cipherwallet.app

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject

class VaultDatabase(context: Context) {
    private val appContext = context.applicationContext
    private var helper: SupportSQLiteOpenHelper? = null
    private var db: SupportSQLiteDatabase? = null

    fun open(passphrase: ByteArray) {
        close()
        System.loadLibrary("sqlcipher")
        val factory = SupportOpenHelperFactory(passphrase)
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS vault_items (" +
                        "id TEXT PRIMARY KEY NOT NULL, data TEXT NOT NULL, created_at INTEGER NOT NULL)"
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
            }
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(appContext)
            .name(DB_NAME)
            .callback(callback)
            .build()
        helper = factory.create(config)
        val writable = helper!!.writableDatabase
        writable.execSQL(
            "CREATE TABLE IF NOT EXISTS vault_items (" +
                "id TEXT PRIMARY KEY NOT NULL, data TEXT NOT NULL, created_at INTEGER NOT NULL)"
        )
        db = writable
    }

    fun close() {
        try {
            helper?.close()
        } catch (_: Exception) {
        }
        helper = null
        db = null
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

    fun deleteDatabaseFiles(context: Context) {
        close()
        try {
            context.deleteDatabase(DB_NAME)
        } catch (_: Exception) {
        }
        val file = context.getDatabasePath(DB_NAME)
        val dir = file.parentFile
        dir?.listFiles()?.forEach { f ->
            if (f.name.startsWith(DB_NAME)) {
                try {
                    f.delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    companion object {
        private const val DB_NAME = "cipherwallet.db"
    }
}
