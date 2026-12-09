package com.venomai.free.data.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local SQLite database for Venom Ai Phase 7 & Phase 8 features:
 * - Expenses tracker
 * - Voice notes & quick journal
 * - Daily habits tracker
 * - Saved parking spots (GPS + note)
 *
 * Uses native Android SDK SQLiteOpenHelper (zero KSP/KAPT annotation-processor risk,
 * 100% offline-first, fast, and crash-safe).
 */
class VenomLocalDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {

    companion object {
        private const val DB_NAME = "venom_ai_local_data.db"
        private const val DB_VERSION = 1

        private const val TABLE_EXPENSES = "expenses"
        private const val TABLE_VOICE_NOTES = "voice_notes"
        private const val TABLE_HABITS = "habits"
        private const val TABLE_PARKING_SPOTS = "parking_spots"

        @Volatile
        private var instance: VenomLocalDatabase? = null

        fun getInstance(context: Context): VenomLocalDatabase {
            return instance ?: synchronized(this) {
                instance ?: VenomLocalDatabase(context.applicationContext).also { instance = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_EXPENSES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                amount REAL NOT NULL,
                currency TEXT NOT NULL DEFAULT 'INR',
                category TEXT NOT NULL DEFAULT 'General',
                note TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_VOICE_NOTES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                content TEXT NOT NULL,
                tags TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_HABITS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                streak INTEGER NOT NULL DEFAULT 0,
                last_completed_day TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PARKING_SPOTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                label TEXT NOT NULL DEFAULT 'Parked Car',
                note TEXT NOT NULL DEFAULT '',
                saved_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    // ─── EXPENSES ─────────────────────────────────────────────────────────────────

    fun addExpense(amount: Double, currency: String, category: String, note: String): Long {
        val values = ContentValues().apply {
            put("amount", amount)
            put("currency", currency.ifBlank { "INR" })
            put("category", category.ifBlank { "General" })
            put("note", note)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TABLE_EXPENSES, null, values)
    }

    fun getExpenseSummary(sinceMillis: Long = 0L, limit: Int = 20): JSONObject {
        val items = JSONArray()
        var total = 0.0
        val byCategory = mutableMapOf<String, Double>()
        readableDatabase.query(
            TABLE_EXPENSES,
            arrayOf("id", "amount", "currency", "category", "note", "created_at"),
            if (sinceMillis > 0L) "created_at >= ?" else null,
            if (sinceMillis > 0L) arrayOf(sinceMillis.toString()) else null,
            null,
            null,
            "created_at DESC",
            limit.coerceIn(1, 100).toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val amt = cursor.getDouble(1)
                val cat = cursor.getString(3)
                total += amt
                byCategory[cat] = (byCategory[cat] ?: 0.0) + amt
                items.put(
                    JSONObject()
                        .put("id", cursor.getLong(0))
                        .put("amount", amt)
                        .put("currency", cursor.getString(2))
                        .put("category", cat)
                        .put("note", cursor.getString(4))
                        .put("created_at", cursor.getLong(5))
                )
            }
        }
        val catJson = JSONObject()
        byCategory.forEach { (k, v) -> catJson.put(k, v) }
        return JSONObject()
            .put("total", total)
            .put("count", items.length())
            .put("by_category", catJson)
            .put("recent_expenses", items)
    }

    // ─── VOICE NOTES ──────────────────────────────────────────────────────────────

    fun addVoiceNote(title: String, content: String, tags: String = ""): Long {
        val values = ContentValues().apply {
            put("title", title.ifBlank { "Quick Note" })
            put("content", content)
            put("tags", tags)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TABLE_VOICE_NOTES, null, values)
    }

    fun searchVoiceNotes(query: String = "", limit: Int = 15): JSONArray {
        val arr = JSONArray()
        val hasQuery = query.isNotBlank()
        val selection = if (hasQuery) "title LIKE ? OR content LIKE ? OR tags LIKE ?" else null
        val pattern = "%${query.trim()}%"
        val args = if (hasQuery) arrayOf(pattern, pattern, pattern) else null
        readableDatabase.query(
            TABLE_VOICE_NOTES,
            arrayOf("id", "title", "content", "tags", "created_at"),
            selection,
            args,
            null,
            null,
            "created_at DESC",
            limit.coerceIn(1, 50).toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                arr.put(
                    JSONObject()
                        .put("id", cursor.getLong(0))
                        .put("title", cursor.getString(1))
                        .put("content", cursor.getString(2))
                        .put("tags", cursor.getString(3))
                        .put("created_at", cursor.getLong(4))
                )
            }
        }
        return arr
    }

    // ─── HABITS ───────────────────────────────────────────────────────────────────

    fun logHabit(habitName: String, todayKey: String): JSONObject {
        val cleanName = habitName.trim().ifBlank { "Daily Habit" }
        var currentStreak = 0
        var lastDay = ""
        var existingId = -1L

        readableDatabase.query(
            TABLE_HABITS,
            arrayOf("id", "streak", "last_completed_day"),
            "LOWER(name) = LOWER(?)",
            arrayOf(cleanName),
            null,
            null,
            null,
            "1"
        ).use { c ->
            if (c.moveToFirst()) {
                existingId = c.getLong(0)
                currentStreak = c.getInt(1)
                lastDay = c.getString(2)
            }
        }

        val newStreak = if (lastDay == todayKey) currentStreak.coerceAtLeast(1) else currentStreak + 1
        if (existingId == -1L) {
            val values = ContentValues().apply {
                put("name", cleanName)
                put("streak", 1)
                put("last_completed_day", todayKey)
                put("created_at", System.currentTimeMillis())
            }
            writableDatabase.insert(TABLE_HABITS, null, values)
        } else {
            val values = ContentValues().apply {
                put("streak", newStreak)
                put("last_completed_day", todayKey)
            }
            writableDatabase.update(TABLE_HABITS, values, "id = ?", arrayOf(existingId.toString()))
        }
        return JSONObject()
            .put("habit", cleanName)
            .put("streak", newStreak)
            .put("completed_today", true)
            .put("date", todayKey)
    }

    fun listHabits(): JSONArray {
        val arr = JSONArray()
        readableDatabase.query(
            TABLE_HABITS,
            arrayOf("id", "name", "streak", "last_completed_day"),
            null,
            null,
            null,
            null,
            "streak DESC"
        ).use { c ->
            while (c.moveToNext()) {
                arr.put(
                    JSONObject()
                        .put("id", c.getLong(0))
                        .put("name", c.getString(1))
                        .put("streak", c.getInt(2))
                        .put("last_completed_day", c.getString(3))
                )
            }
        }
        return arr
    }

    // ─── PARKING SPOTS ────────────────────────────────────────────────────────────

    fun saveParkingSpot(latitude: Double, longitude: Double, label: String, note: String): Long {
        val values = ContentValues().apply {
            put("latitude", latitude)
            put("longitude", longitude)
            put("label", label.ifBlank { "Parked Vehicle" })
            put("note", note)
            put("saved_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TABLE_PARKING_SPOTS, null, values)
    }

    fun getLatestParkingSpot(): JSONObject? {
        readableDatabase.query(
            TABLE_PARKING_SPOTS,
            arrayOf("id", "latitude", "longitude", "label", "note", "saved_at"),
            null,
            null,
            null,
            null,
            "saved_at DESC",
            "1"
        ).use { c ->
            if (c.moveToFirst()) {
                return JSONObject()
                    .put("id", c.getLong(0))
                    .put("latitude", c.getDouble(1))
                    .put("longitude", c.getDouble(2))
                    .put("label", c.getString(3))
                    .put("note", c.getString(4))
                    .put("saved_at", c.getLong(5))
            }
        }
        return null
    }
}
