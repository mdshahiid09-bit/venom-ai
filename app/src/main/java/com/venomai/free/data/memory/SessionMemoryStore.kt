package com.venomai.free.data.memory

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.venomai.free.data.model.PlanTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Per-account encrypted atomic local Session Memory Store (v2).
 * - Zero Room/KSP/KAPT: uses kotlinx.serialization + AES-256-GCM encrypted file with atomic `.tmp` rename.
 * - Encryption key lives inside EncryptedSharedPreferences (MasterKey AES256_GCM, Throwable-safe recovery).
 * - Strictly account-isolated by SHA-256 hash of signed-in Firebase UID ("local_guest" when signed out).
 * - Redacts EVERY turn, summary, and fact through [SessionSecretRedactor] before persisting.
 * - Atomic finalization guard ensures each session summarizes cleanly once.
 */
class SessionMemoryStore private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val dataFile = File(appContext.filesDir, ENCRYPTED_FILE_NAME)
    private val tempFile = File(appContext.filesDir, "$ENCRYPTED_FILE_NAME.tmp")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val keyPrefs: SharedPreferences = createSafeEncryptedPrefs(appContext)
    private val finalizedSessions = ConcurrentHashMap.newKeySet<String>()
    private val lock = Any()

    @Volatile
    private var state: SessionMemoryState = loadStateFromDisk()

    private val _sessionsFlow = MutableStateFlow(state.sessions)
    val sessionsFlow: StateFlow<List<PersistentSessionRecord>> = _sessionsFlow.asStateFlow()

    private val _pinnedFactsFlow = MutableStateFlow(state.pinnedCoreFacts)
    val pinnedFactsFlow: StateFlow<List<PinnedFactRecord>> = _pinnedFactsFlow.asStateFlow()

    private fun createSafeEncryptedPrefs(ctx: Context): SharedPreferences {
        fun build(): SharedPreferences {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                ctx,
                KEY_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        return try {
            build()
        } catch (_: Throwable) {
            runCatching { ctx.deleteSharedPreferences(KEY_PREFS_NAME) }
            try {
                build()
            } catch (_: Throwable) {
                ctx.getSharedPreferences(KEY_PREFS_FALLBACK, Context.MODE_PRIVATE)
            }
        }
    }

    private fun getOrCreateAesKey(): ByteArray {
        val existing = keyPrefs.getString(KEY_AES_BLOB, null)
        if (!existing.isNullOrBlank()) {
            val decoded = runCatching { Base64.decode(existing, Base64.NO_WRAP) }.getOrNull()
            if (decoded != null && decoded.size == 32) return decoded
        }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        keyPrefs.edit().putString(KEY_AES_BLOB, Base64.encodeToString(fresh, Base64.NO_WRAP)).apply()
        return fresh
    }

    private fun encrypt(plainBytes: ByteArray): ByteArray {
        val key = SecretKeySpec(getOrCreateAesKey(), "AES")
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainBytes)
        return iv + ciphertext
    }

    private fun decrypt(payload: ByteArray): ByteArray {
        require(payload.size > GCM_IV_BYTES) { "Corrupted encrypted session store" }
        val key = SecretKeySpec(getOrCreateAesKey(), "AES")
        val iv = payload.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = payload.copyOfRange(GCM_IV_BYTES, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun loadStateFromDisk(): SessionMemoryState {
        if (!dataFile.exists()) return SessionMemoryState()
        return runCatching {
            val raw = decrypt(dataFile.readBytes())
            val text = raw.toString(Charsets.UTF_8)
            if (text.isBlank()) SessionMemoryState() else json.decodeFromString<SessionMemoryState>(text)
        }.getOrDefault(SessionMemoryState())
    }

    private fun persistLocked(next: SessionMemoryState) {
        state = next
        _sessionsFlow.value = next.sessions
        _pinnedFactsFlow.value = next.pinnedCoreFacts
        runCatching {
            val encoded = json.encodeToString(next).toByteArray(Charsets.UTF_8)
            val encrypted = encrypt(encoded)
            tempFile.writeBytes(encrypted)
            if (!tempFile.renameTo(dataFile)) {
                dataFile.writeBytes(encrypted)
                runCatching { tempFile.delete() }
            }
        }
    }

    fun getSessionsForAccount(accountKey: String): List<PersistentSessionRecord> =
        SessionMemoryPolicy.filterByAccount(state.sessions, accountKey)

    fun getPinnedFactsForAccount(accountKey: String): List<PinnedFactRecord> =
        SessionMemoryPolicy.filterFactsByAccount(state.pinnedCoreFacts, accountKey)

    fun getSession(sessionId: String, accountKey: String): PersistentSessionRecord? =
        state.sessions.firstOrNull { it.sessionId == sessionId && it.accountKey == accountKey }

    fun recordTurn(
        sessionId: String,
        accountKey: String,
        mode: SessionMode,
        role: String,
        rawText: String,
        timestampMs: Long = System.currentTimeMillis()
    ): PersistentSessionRecord? {
        val redacted = SessionSecretRedactor.redact(rawText.trim())
        if (redacted.isBlank() || sessionId.isBlank() || accountKey.isBlank()) return null

        val normalizedRole = if (role.equals("USER", ignoreCase = true)) "USER" else "VENOM"
        val turn = SessionTurn(role = normalizedRole, text = redacted, timestampMs = timestampMs)

        synchronized(lock) {
            val list = state.sessions.toMutableList()
            val idx = list.indexOfFirst { it.sessionId == sessionId && it.accountKey == accountKey }
            val existing = if (idx >= 0) list[idx] else null
            val mergedTurns = ((existing?.turns ?: emptyList()) + turn).takeLast(MAX_TURNS_PER_SESSION)
            val title = if (existing == null || existing.title == "New Session" || existing.title == "Empty Session") {
                SessionSummaryEngine.buildDeterministicTitle(mergedTurns)
            } else existing.title

            val updated = if (existing == null) {
                PersistentSessionRecord(
                    sessionId = sessionId,
                    accountKey = accountKey,
                    mode = mode,
                    startedAtMs = timestampMs,
                    endedAtMs = 0L,
                    title = title,
                    turns = mergedTurns,
                    rollingSummary = "",
                    keyFacts = emptyList(),
                    isPinned = false
                )
            } else {
                existing.copy(
                    title = title,
                    turns = mergedTurns,
                    endedAtMs = timestampMs
                )
            }

            if (idx >= 0) list[idx] = updated else list.add(0, updated)
            persistLocked(state.copy(sessions = list))
            // Allow re-finalization if user continues talking in the same session
            finalizedSessions.remove("$accountKey::$sessionId")
            return updated
        }
    }

    fun shouldTriggerRollingSummary(sessionId: String, accountKey: String): Boolean {
        val session = getSession(sessionId, accountKey) ?: return false
        return session.turns.isNotEmpty() &&
            session.turns.size % SessionMemoryPolicy.ROLLING_SUMMARY_TURN_INTERVAL == 0
    }

    fun updateSummaryAndFacts(
        sessionId: String,
        accountKey: String,
        summary: String,
        keyFacts: List<String>,
        endedAtMs: Long = 0L,
        tier: PlanTier = PlanTier.FREE,
        isAdminUnlimited: Boolean = false
    ): PersistentSessionRecord? {
        val cleanSummary = SessionSecretRedactor.redact(summary.trim()).take(320)
        val cleanFacts = keyFacts
            .map { SessionSecretRedactor.redact(it.trim()).take(140) }
            .filter { it.length >= 6 }
            .distinctBy { it.lowercase() }
            .take(8)

        synchronized(lock) {
            val list = state.sessions.toMutableList()
            val idx = list.indexOfFirst { it.sessionId == sessionId && it.accountKey == accountKey }
            if (idx < 0) return null
            val existing = list[idx]
            val updated = existing.copy(
                rollingSummary = cleanSummary.ifBlank { existing.rollingSummary },
                keyFacts = if (cleanFacts.isNotEmpty()) cleanFacts else existing.keyFacts,
                endedAtMs = if (endedAtMs > 0L) endedAtMs else existing.endedAtMs,
                title = if (existing.title == "New Session" || existing.title == "Empty Session") {
                    SessionSummaryEngine.buildDeterministicTitle(existing.turns)
                } else existing.title
            )
            list[idx] = updated
            val pruned = SessionMemoryPolicy.pruneForRetention(
                sessions = list,
                accountKey = accountKey,
                tier = tier,
                isAdminUnlimited = isAdminUnlimited,
                nowMs = System.currentTimeMillis()
            )
            persistLocked(state.copy(sessions = pruned))
            return updated
        }
    }

    fun claimFinalization(sessionId: String, accountKey: String): Boolean {
        if (sessionId.isBlank() || accountKey.isBlank()) return false
        return finalizedSessions.add("$accountKey::$sessionId")
    }

    fun togglePinSession(sessionId: String, accountKey: String): Boolean {
        synchronized(lock) {
            var nowPinned = false
            val updated = state.sessions.map { s ->
                if (s.sessionId == sessionId && s.accountKey == accountKey) {
                    nowPinned = !s.isPinned
                    s.copy(isPinned = nowPinned)
                } else s
            }
            persistLocked(state.copy(sessions = updated))
            return nowPinned
        }
    }

    fun addPinnedCoreFact(accountKey: String, rawFact: String): PinnedFactRecord? {
        val redacted = SessionSecretRedactor.redact(rawFact.trim()).take(160)
        if (redacted.length < 4 || accountKey.isBlank()) return null
        synchronized(lock) {
            val exists = state.pinnedCoreFacts.any {
                it.accountKey == accountKey && it.text.equals(redacted, ignoreCase = true)
            }
            if (exists) return null
            val record = PinnedFactRecord(
                id = "pf_${UUID.randomUUID().toString().take(10)}",
                accountKey = accountKey,
                text = redacted,
                createdAtMs = System.currentTimeMillis()
            )
            persistLocked(state.copy(pinnedCoreFacts = listOf(record) + state.pinnedCoreFacts))
            return record
        }
    }

    fun togglePinCoreFact(accountKey: String, rawFact: String): Boolean {
        val redacted = SessionSecretRedactor.redact(rawFact.trim()).take(160)
        synchronized(lock) {
            val match = state.pinnedCoreFacts.firstOrNull {
                it.accountKey == accountKey && it.text.equals(redacted, ignoreCase = true)
            }
            return if (match != null) {
                persistLocked(state.copy(pinnedCoreFacts = state.pinnedCoreFacts.filterNot { it.id == match.id }))
                false
            } else {
                addPinnedCoreFact(accountKey, redacted) != null
            }
        }
    }

    fun deletePinnedCoreFact(accountKey: String, factId: String) {
        synchronized(lock) {
            persistLocked(
                state.copy(
                    pinnedCoreFacts = state.pinnedCoreFacts.filterNot {
                        it.accountKey == accountKey && it.id == factId
                    }
                )
            )
        }
    }

    fun deleteSession(sessionId: String, accountKey: String) {
        synchronized(lock) {
            val next = state.sessions.filterNot { it.sessionId == sessionId && it.accountKey == accountKey }
            persistLocked(state.copy(sessions = next))
            finalizedSessions.remove("$accountKey::$sessionId")
        }
    }

    fun clearAllForAccount(accountKey: String) {
        synchronized(lock) {
            val remainingSessions = state.sessions.filterNot { it.accountKey == accountKey }
            persistLocked(state.copy(sessions = remainingSessions))
            finalizedSessions.removeIf { it.startsWith("$accountKey::") }
        }
    }

    fun searchPastSessions(
        accountKey: String,
        query: String,
        maxMatches: Int = 6
    ): List<SessionSearchHit> =
        SessionMemoryPolicy.searchSessions(state.sessions, accountKey, query, maxMatches)

    fun buildSearchToolResponse(accountKey: String, query: String, maxMatches: Int = 6): String =
        SessionMemoryPolicy.formatSearchHitsForTool(query, searchPastSessions(accountKey, query, maxMatches))

    fun buildCompactRecallContext(
        accountKey: String,
        activeSessionId: String = "",
        activeSessionSummary: String = ""
    ): String = SessionMemoryPolicy.buildCompactRecallContext(
        pinnedCoreFacts = state.pinnedCoreFacts,
        sessions = state.sessions,
        accountKey = accountKey,
        activeSessionId = activeSessionId,
        activeSessionSummary = activeSessionSummary
    )

    companion object {
        private const val ENCRYPTED_FILE_NAME = "venom_session_memory_v2.enc"
        private const val KEY_PREFS_NAME = "venom_session_memory_key_vault"
        private const val KEY_PREFS_FALLBACK = "venom_session_memory_key_vault_fallback"
        private const val KEY_AES_BLOB = "aes256_gcm_key"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val MAX_TURNS_PER_SESSION = 200

        @Volatile
        private var instance: SessionMemoryStore? = null

        fun getInstance(context: Context): SessionMemoryStore {
            return instance ?: synchronized(this) {
                instance ?: SessionMemoryStore(context.applicationContext).also { instance = it }
            }
        }

        fun resolveAccountKey(uid: String?): String {
            val clean = uid?.trim().orEmpty()
            if (clean.isBlank()) return "local_guest"
            val digest = MessageDigest.getInstance("SHA-256").digest("venom_acct::$clean".toByteArray(Charsets.UTF_8))
            return "acct_" + digest.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
