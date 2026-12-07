package com.venomai.free.data.remote

import android.content.Context
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Privacy-conscious Firebase Analytics wrapper for Venom AI.
 * Strictly prohibits logging personal profile data, private conversation text,
 * memories, API keys, license keys, or high-cardinality user identifiers.
 */
class VenomAnalytics(context: Context) {
    private val appContext = context.applicationContext

    private fun analyticsOrNull(): FirebaseAnalytics? {
        return try {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                null
            } else {
                FirebaseAnalytics.getInstance(appContext)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun logSafeEvent(eventName: String, params: Map<String, String> = emptyMap()) {
        val cleanName = sanitizeEventName(eventName) ?: return
        val analytics = analyticsOrNull() ?: return
        try {
            val bundle = Bundle().apply {
                params.entries.take(MAX_PARAMS).forEach { (k, v) ->
                    val safeKey = sanitizeKey(k)
                    if (safeKey != null && !isDisallowedKey(safeKey)) {
                        putString(safeKey, v.trim().take(MAX_VALUE_LEN))
                    }
                }
            }
            analytics.logEvent(cleanName, bundle)
        } catch (_: Exception) {
            // Non-fatal analytics failure
        }
    }

    companion object {
        private const val MAX_PARAMS = 6
        private const val MAX_VALUE_LEN = 48
        private val ALLOWED_EVENTS = setOf(
            "venom_app_started",
            "venom_live_started",
            "venom_rtdb_sync_ok",
            "venom_rtdb_sync_fallback",
            "venom_girlfriend_mode_toggled"
        )
        private val DISALLOWED_KEYS = setOf(
            "api_key", "key", "token", "secret", "password", "email", "phone",
            "message", "prompt", "transcript", "memory", "license_key", "dob", "religion"
        )

        fun sanitizeEventName(raw: String): String? {
            val clean = raw.trim().lowercase()
            return if (clean in ALLOWED_EVENTS) clean else null
        }

        fun sanitizeKey(raw: String): String? {
            val clean = raw.trim().lowercase().replace(Regex("[^a-z0-9_]"), "")
            return if (clean.length in 1..32) clean else null
        }

        fun isDisallowedKey(key: String): Boolean {
            val lower = key.lowercase()
            return DISALLOWED_KEYS.any { lower.contains(it) }
        }
    }
}
