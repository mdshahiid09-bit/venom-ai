package com.venomai.free.data.remote

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class AnnouncementAnalyticsEvent(val fieldName: String) {
    DELIVERED("deliveredAtMs"),
    VIEWED("viewedAtMs"),
    DISMISSED("dismissedAtMs")
}

/**
 * Privacy-conscious, deduplicated announcement analytics tracker.
 * Uses silent Firebase Anonymous Auth (`auth.uid`) to write at most once per
 * (announcementId, event) under `/announcement_analytics/<annId>/<uid>`.
 */
class AnnouncementAnalyticsTracker(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun recordEventOnce(rawAnnId: String, event: AnnouncementAnalyticsEvent) {
        val cleanId = sanitizeAnnouncementId(rawAnnId)
        if (cleanId.isEmpty()) return
        val key = dedupKey(cleanId, event)
        if (prefs.getBoolean(key, false)) return

        val uid = ensureSignedInUid() ?: return
        val db = getDatabaseOrNull() ?: return

        val payload = mapOf<String, Any>(
            "uid" to uid,
            "updatedAtMs" to ServerValue.TIMESTAMP,
            event.fieldName to ServerValue.TIMESTAMP
        )
        val ok = try {
            withTimeoutOrNull(WRITE_TIMEOUT_MS) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    db.getReference("announcement_analytics/$cleanId/$uid")
                        .updateChildren(payload) { error, _ ->
                            if (cont.isActive) cont.resume(error == null)
                        }
                }
            } ?: false
        } catch (_: Exception) {
            false
        }
        if (ok) {
            prefs.edit().putBoolean(key, true).apply()
        }
    }

    private suspend fun ensureSignedInUid(): String? {
        return try {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (FirebaseApp.getApps(appContext).isEmpty()) return null
            val auth = FirebaseAuth.getInstance()
            val existing = auth.currentUser?.uid
            if (!existing.isNullOrBlank()) return existing
            withTimeoutOrNull(AUTH_TIMEOUT_MS) {
                suspendCancellableCoroutine<String?> { cont ->
                    auth.signInAnonymously()
                        .addOnSuccessListener { result ->
                            if (cont.isActive) cont.resume(result.user?.uid)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getDatabaseOrNull(): FirebaseDatabase? {
        return try {
            if (FirebaseApp.getApps(appContext).isEmpty()) null
            else FirebaseDatabase.getInstance(FirebaseRtdbPaths.RTDB_URL)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "venom_ann_analytics"
        private const val AUTH_TIMEOUT_MS = 6_000L
        private const val WRITE_TIMEOUT_MS = 6_000L

        fun sanitizeAnnouncementId(raw: String): String =
            raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "")

        fun dedupKey(annId: String, event: AnnouncementAnalyticsEvent): String =
            "sent_${annId}_${event.name.lowercase()}"

        fun shouldRecordOnce(
            annId: String,
            event: AnnouncementAnalyticsEvent,
            alreadySentKeys: Set<String>
        ): Boolean {
            val clean = sanitizeAnnouncementId(annId)
            if (clean.isEmpty()) return false
            return dedupKey(clean, event) !in alreadySentKeys
        }
    }
}
