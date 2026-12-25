package com.venomai.free.taskagent.liveactivity

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Zero-dependency SQLiteOpenHelper (WAL mode) persisting every live Agy activity event
 * immediately so killing and reopening the app restores the exact timeline & summary card.
 */
class AgyActivityEventDb(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val DB_NAME = "venom_agy_activity.db"
        private const val DB_VERSION = 1
        private const val TABLE_EVENTS = "activity_events"
        private const val TABLE_SUMMARIES = "turn_summaries"
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        runCatching { db.enableWriteAheadLogging() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_EVENTS (
                id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                turn_id TEXT NOT NULL,
                step_index INTEGER NOT NULL,
                started_at_ms INTEGER NOT NULL,
                payload_json TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_events_session ON $TABLE_EVENTS(session_id, started_at_ms)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SUMMARIES (
                turn_id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                finished_at_ms INTEGER NOT NULL,
                payload_json TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_summaries_session ON $TABLE_SUMMARIES(session_id, finished_at_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Non-destructive additive migrations only
        onCreate(db)
    }

    fun upsertEvent(event: AgyActivityEvent) {
        runCatching {
            val safeEvent = event.copy(
                title = AgySecretMasker.mask(event.title),
                detail = AgySecretMasker.mask(event.detail),
                command = AgySecretMasker.mask(event.command),
                commandOutput = AgySecretMasker.mask(event.commandOutput),
                thinkingText = AgySecretMasker.mask(event.thinkingText)
            )
            val cv = ContentValues().apply {
                put("id", safeEvent.id)
                put("session_id", safeEvent.sessionId)
                put("turn_id", safeEvent.turnId)
                put("step_index", safeEvent.stepIndex)
                put("started_at_ms", safeEvent.startedAtMs)
                put("payload_json", json.encodeToString(safeEvent))
            }
            writableDatabase.insertWithOnConflict(TABLE_EVENTS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadEventsForSession(sessionId: String, limit: Int = 300): List<AgyActivityEvent> {
        return runCatching {
            val out = mutableListOf<AgyActivityEvent>()
            readableDatabase.rawQuery(
                "SELECT payload_json FROM $TABLE_EVENTS WHERE session_id = ? ORDER BY started_at_ms ASC, step_index ASC LIMIT ?",
                arrayOf(sessionId, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val raw = c.getString(0) ?: continue
                    runCatching { json.decodeFromString<AgyActivityEvent>(raw) }.getOrNull()?.let { out += it }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    fun saveTurnSummary(summary: AgyTurnSummary) {
        runCatching {
            val cv = ContentValues().apply {
                put("turn_id", summary.turnId)
                put("session_id", summary.sessionId)
                put("finished_at_ms", summary.finishedAtMs)
                put("payload_json", json.encodeToString(summary))
            }
            writableDatabase.insertWithOnConflict(TABLE_SUMMARIES, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadSummariesForSession(sessionId: String, limit: Int = 20): List<AgyTurnSummary> {
        return runCatching {
            val out = mutableListOf<AgyTurnSummary>()
            readableDatabase.rawQuery(
                "SELECT payload_json FROM $TABLE_SUMMARIES WHERE session_id = ? ORDER BY finished_at_ms DESC LIMIT ?",
                arrayOf(sessionId, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val raw = c.getString(0) ?: continue
                    runCatching { json.decodeFromString<AgyTurnSummary>(raw) }.getOrNull()?.let { out += it }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    fun clearSession(sessionId: String) {
        runCatching {
            writableDatabase.delete(TABLE_EVENTS, "session_id = ?", arrayOf(sessionId))
            writableDatabase.delete(TABLE_SUMMARIES, "session_id = ?", arrayOf(sessionId))
        }
    }
}
