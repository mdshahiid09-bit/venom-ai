package com.venomai.free.mood

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

class VenomMoodStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun todayIsoDate(): String {
        return runCatching { LocalDate.now().toString() }.getOrDefault("")
    }

    fun load(): VenomMoodState {
        val raw = prefs.getString(KEY_STATE_JSON, null) ?: return VenomMoodState(
            lastActiveLocalDate = todayIsoDate()
        )
        return runCatching {
            json.decodeFromString<VenomMoodState>(raw)
        }.getOrElse {
            VenomMoodState(lastActiveLocalDate = todayIsoDate())
        }
    }

    fun save(state: VenomMoodState) {
        runCatching {
            prefs.edit().putString(KEY_STATE_JSON, json.encodeToString(state)).apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "venom_mood_store_v1"
        private const val KEY_STATE_JSON = "mood_state_json"
    }
}
