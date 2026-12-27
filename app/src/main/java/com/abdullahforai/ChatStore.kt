package com.abdullahforai

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray

data class StoredChat(
    val id: String,
    val title: String,
    val pinned: Boolean,
    val updatedAt: Long
)

data class StoredMessage(
    val role: String,
    val text: String
)

/** SQLite-backed conversation storage. Messages are stored independently, not in one large preferences value. */
class ChatStore(context: Context) : SQLiteOpenHelper(context, "abdullah_conversations.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE chats (" +
                "id TEXT PRIMARY KEY, title TEXT NOT NULL, pinned INTEGER NOT NULL DEFAULT 0, " +
                "summary TEXT NOT NULL DEFAULT '', instructions TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE messages (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, chat_id TEXT NOT NULL, role TEXT NOT NULL, " +
                "content TEXT NOT NULL, created_at INTEGER NOT NULL, " +
                "FOREIGN KEY(chat_id) REFERENCES chats(id) ON DELETE CASCADE)"
        )
        db.execSQL("CREATE INDEX idx_messages_chat_id ON messages(chat_id, id)")
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun ensureChat(id: String) {
        val values = ContentValues().apply {
            put("id", id)
            put("title", "محادثة جديدة")
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("chats", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun append(chatId: String, role: String, text: String) {
        ensureChat(chatId)
        val db = writableDatabase
        db.beginTransaction()
        try {
            val message = ContentValues().apply {
                put("chat_id", chatId)
                put("role", role)
                put("content", text)
                put("created_at", System.currentTimeMillis())
            }
            db.insertOrThrow("messages", null, message)
            val update = ContentValues().apply {
                put("updated_at", System.currentTimeMillis())
            }
            if (role == "user") {
                db.rawQuery("SELECT COUNT(*), (SELECT title FROM chats WHERE id=?) FROM messages WHERE chat_id=?", arrayOf(chatId, chatId)).use { cursor ->
                    if (cursor.moveToFirst() && cursor.getInt(0) == 1 && cursor.getString(1) == "محادثة جديدة") {
                        update.put("title", text.take(48))
                    }
                }
            }
            db.update("chats", update, "id=?", arrayOf(chatId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun messages(chatId: String, limit: Int = 0): List<StoredMessage> {
        val result = ArrayList<StoredMessage>()
        val sql = if (limit > 0) {
            "SELECT role, content FROM messages WHERE chat_id=? ORDER BY id DESC LIMIT $limit"
        } else {
            "SELECT role, content FROM messages WHERE chat_id=? ORDER BY id ASC"
        }
        readableDatabase.rawQuery(sql, arrayOf(chatId)).use { cursor ->
            while (cursor.moveToNext()) result.add(StoredMessage(cursor.getString(0), cursor.getString(1)))
        }
        if (limit > 0) result.reverse()
        return result
    }

    fun chats(): List<StoredChat> {
        val result = ArrayList<StoredChat>()
        readableDatabase.rawQuery(
            "SELECT id, title, pinned, updated_at FROM chats ORDER BY pinned DESC, updated_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(StoredChat(cursor.getString(0), cursor.getString(1), cursor.getInt(2) != 0, cursor.getLong(3)))
            }
        }
        return result
    }

    fun rename(chatId: String, title: String) {
        val values = ContentValues().apply { put("title", title.take(48)) }
        writableDatabase.update("chats", values, "id=?", arrayOf(chatId))
    }

    fun setPinned(chatId: String, pinned: Boolean) {
        val values = ContentValues().apply { put("pinned", if (pinned) 1 else 0) }
        writableDatabase.update("chats", values, "id=?", arrayOf(chatId))
    }

    fun delete(chatId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("messages", "chat_id=?", arrayOf(chatId))
            db.delete("chats", "id=?", arrayOf(chatId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun summary(chatId: String): String = getChatField(chatId, "summary")
    fun instructions(chatId: String): String = getChatField(chatId, "instructions")

    fun setSummary(chatId: String, value: String) = setChatField(chatId, "summary", value)
    fun setInstructions(chatId: String, value: String) = setChatField(chatId, "instructions", value)

    private fun getChatField(chatId: String, field: String): String {
        require(field == "summary" || field == "instructions")
        readableDatabase.rawQuery("SELECT $field FROM chats WHERE id=?", arrayOf(chatId)).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) ?: "" else ""
        }
    }

    private fun setChatField(chatId: String, field: String, value: String) {
        require(field == "summary" || field == "instructions")
        ensureChat(chatId)
        val values = ContentValues().apply { put(field, value) }
        writableDatabase.update("chats", values, "id=?", arrayOf(chatId))
    }

    /** One-time migration from the first prototype's SharedPreferences JSON format. */
    fun migrateLegacy(preferences: android.content.SharedPreferences) {
        if (preferences.getBoolean("chat_store_migrated", false)) return
        val keys = preferences.all.keys.filter { it.startsWith("messages_") }
        for (key in keys) {
            val chatId = key.removePrefix("messages_")
            ensureChat(chatId)
            val array = try { JSONArray(preferences.getString(key, "[]")) } catch (_: Exception) { JSONArray() }
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val role = item.optString("role", "user")
                if (role == "user" || role == "assistant") append(chatId, role, item.optString("text"))
            }
            val title = preferences.getString("title_$chatId", null)
            if (!title.isNullOrBlank()) rename(chatId, title)
            setPinned(chatId, preferences.getBoolean("pinned_$chatId", false))
            setSummary(chatId, preferences.getString("summary_$chatId", "") ?: "")
            setInstructions(chatId, preferences.getString("instructions_$chatId", "") ?: "")
        }
        preferences.edit().putBoolean("chat_store_migrated", true).apply()
    }
}
