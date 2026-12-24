package com.venomai.free.wavoice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class WhatsAppVoiceNoteStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(): WhatsAppVoiceNoteConfig = WhatsAppVoiceNoteConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, true),
        maxDurationSeconds = prefs.getInt(KEY_MAX_DURATION, 30),
        tempVolumePercent = prefs.getInt(KEY_TEMP_VOLUME, 85),
        defaultToneMode = WhatsAppVoiceNoteToneMode.fromId(
            prefs.getString(KEY_TONE_MODE, WhatsAppVoiceNoteToneMode.AUTO_ACTIVE_MOOD.id).orEmpty()
        ),
        allowDirectSendKeyword = prefs.getBoolean(KEY_ALLOW_DIRECT, true),
        saveAudioCopyLocally = prefs.getBoolean(KEY_SAVE_LOCAL, false)
    ).clamped()

    fun saveConfig(config: WhatsAppVoiceNoteConfig) {
        val clean = config.clamped()
        prefs.edit()
            .putBoolean(KEY_ENABLED, clean.enabled)
            .putInt(KEY_MAX_DURATION, clean.maxDurationSeconds)
            .putInt(KEY_TEMP_VOLUME, clean.tempVolumePercent)
            .putString(KEY_TONE_MODE, clean.defaultToneMode.id)
            .putBoolean(KEY_ALLOW_DIRECT, clean.allowDirectSendKeyword)
            .putBoolean(KEY_SAVE_LOCAL, clean.saveAudioCopyLocally)
            .apply()
    }

    fun loadHistory(): List<WhatsAppVoiceNoteHistoryItem> {
        val raw = prefs.getString(KEY_HISTORY, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        WhatsAppVoiceNoteHistoryItem(
                            id = o.optString("id"),
                            contactName = o.optString("contactName"),
                            spokenScript = o.optString("spokenScript"),
                            toneLabel = o.optString("toneLabel"),
                            durationSeconds = o.optInt("durationSeconds", 0),
                            status = o.optString("status", "UNKNOWN"),
                            timestampMs = o.optLong("timestampMs", 0L)
                        )
                    )
                }
            }.take(WhatsAppVoiceNoteEngine.MAX_HISTORY_ITEMS)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(items: List<WhatsAppVoiceNoteHistoryItem>) {
        val arr = JSONArray()
        items.take(WhatsAppVoiceNoteEngine.MAX_HISTORY_ITEMS).forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("contactName", item.contactName)
                    put("spokenScript", item.spokenScript)
                    put("toneLabel", item.toneLabel)
                    put("durationSeconds", item.durationSeconds)
                    put("status", item.status)
                    put("timestampMs", item.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    companion object {
        private const val PREFS_NAME = "venom_wa_voice_note_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_MAX_DURATION = "max_duration_sec"
        private const val KEY_TEMP_VOLUME = "temp_volume_pct"
        private const val KEY_TONE_MODE = "tone_mode"
        private const val KEY_ALLOW_DIRECT = "allow_direct_send"
        private const val KEY_SAVE_LOCAL = "save_audio_local"
        private const val KEY_HISTORY = "metadata_history_json"
    }
}
