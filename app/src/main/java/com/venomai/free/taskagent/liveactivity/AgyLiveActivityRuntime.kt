package com.venomai.free.taskagent.liveactivity

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Decoupled runtime hub for real-time Agy activity events, SQLite persistence,
 * shadow-git Undo summaries, and PreToolUse command approval requests.
 * Keeps VenomViewModel.kt completely untouched.
 */
object AgyLiveActivityRuntime {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    @Volatile private var db: AgyActivityEventDb? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var bridgeBaseUrl: String = "http://127.0.0.1:8787"

    private val _eventsBySession = MutableStateFlow<Map<String, List<AgyActivityEvent>>>(emptyMap())
    val eventsBySession: StateFlow<Map<String, List<AgyActivityEvent>>> = _eventsBySession.asStateFlow()

    private val _summariesBySession = MutableStateFlow<Map<String, List<AgyTurnSummary>>>(emptyMap())
    val summariesBySession: StateFlow<Map<String, List<AgyTurnSummary>>> = _summariesBySession.asStateFlow()

    private val _pendingApprovals = MutableStateFlow<List<AgyApprovalRequest>>(emptyList())
    val pendingApprovals: StateFlow<List<AgyApprovalRequest>> = _pendingApprovals.asStateFlow()

    fun init(context: Context, baseUrl: String = "http://127.0.0.1:8787") {
        val app = context.applicationContext
        appContext = app
        if (baseUrl.isNotBlank()) bridgeBaseUrl = baseUrl.trimEnd('/')
        if (db == null) {
            synchronized(this) {
                if (db == null) {
                    db = AgyActivityEventDb(app)
                }
            }
        }
    }

    fun setBridgeUrl(url: String) {
        if (url.isNotBlank()) bridgeBaseUrl = url.trimEnd('/')
    }

    fun loadSessionFromDb(sessionId: String) {
        val database = db ?: return
        scope.launch {
            val events = database.loadEventsForSession(sessionId)
            val summaries = database.loadSummariesForSession(sessionId)
            if (events.isNotEmpty()) {
                _eventsBySession.update { it + (sessionId to events) }
            }
            if (summaries.isNotEmpty()) {
                _summariesBySession.update { it + (sessionId to summaries) }
            }
        }
    }

    fun recordEvent(event: AgyActivityEvent) {
        val safeEvent = event.copy(
            title = AgySecretMasker.mask(event.title),
            detail = AgySecretMasker.mask(event.detail),
            command = AgySecretMasker.mask(event.command),
            commandOutput = AgySecretMasker.mask(event.commandOutput),
            thinkingText = AgySecretMasker.mask(event.thinkingText)
        )
        _eventsBySession.update { map ->
            val current = map[safeEvent.sessionId].orEmpty()
            val merged = AgyActivityMerger.mergeEvent(current, safeEvent)
            map + (safeEvent.sessionId to merged.takeLast(300))
        }
        val database = db ?: return
        scope.launch { database.upsertEvent(safeEvent) }
    }

    fun eventsForTurn(sessionId: String, turnId: String): List<AgyActivityEvent> {
        return _eventsBySession.value[sessionId].orEmpty().filter { it.turnId == turnId }
    }

    fun saveTurnSummary(summary: AgyTurnSummary) {
        _summariesBySession.update { map ->
            val prev = map[summary.sessionId].orEmpty().filterNot { it.turnId == summary.turnId }
            map + (summary.sessionId to (listOf(summary) + prev).take(20))
        }
        val database = db ?: return
        scope.launch { database.saveTurnSummary(summary) }
    }

    fun markFileUndone(sessionId: String, turnId: String, relPath: String) {
        _summariesBySession.update { map ->
            val list = map[sessionId].orEmpty().map { sum ->
                if (sum.turnId != turnId) sum
                else sum.copy(
                    changedFiles = sum.changedFiles.map { f ->
                        if (f.path == relPath) f.copy(undone = true) else f
                    }
                )
            }
            val updated = list.firstOrNull { it.turnId == turnId }
            if (updated != null) scope.launch { db?.saveTurnSummary(updated) }
            map + (sessionId to list)
        }
    }

    fun markAllUndone(sessionId: String, turnId: String) {
        _summariesBySession.update { map ->
            val list = map[sessionId].orEmpty().map { sum ->
                if (sum.turnId != turnId) sum
                else sum.copy(changedFiles = sum.changedFiles.map { it.copy(undone = true) })
            }
            val updated = list.firstOrNull { it.turnId == turnId }
            if (updated != null) scope.launch { db?.saveTurnSummary(updated) }
            map + (sessionId to list)
        }
    }

    fun postApprovalRequest(req: AgyApprovalRequest) {
        _pendingApprovals.update { list ->
            if (list.any { it.id == req.id }) list else list + req
        }
        appContext?.let { AgyTaskForegroundService.showApproval(it, req) }
    }

    fun clearApprovalsForSession(sessionId: String) {
        _pendingApprovals.update { list -> list.filterNot { it.sessionId == sessionId } }
        appContext?.let { AgyTaskForegroundService.dismissApproval(it) }
    }

    fun decideApproval(approvalId: String, decision: String, onDone: ((Boolean) -> Unit)? = null) {
        val matchedReq = _pendingApprovals.value.firstOrNull { it.id == approvalId }
        _pendingApprovals.update { list -> list.filterNot { it.id == approvalId } }
        appContext?.let { AgyTaskForegroundService.dismissApproval(it) }
        // Persist real Always-Allow rule locally so Settings -> Permissions displays & revokes it immediately
        if ((decision == "always_allow_project" || decision == "always_allow") && matchedReq != null) {
            appContext?.let { ctx ->
                com.venomai.free.taskagent.AgyPermissionStore.addAlwaysAllowRule(
                    context = ctx,
                    toolName = matchedReq.toolName,
                    commandOrPath = matchedReq.command,
                    cwd = if (decision == "always_allow_project") matchedReq.cwd else "",
                    syncToBridge = true
                )
            }
        }
        val url = "${bridgeBaseUrl.trimEnd('/')}/v1/approvals/decide"
        scope.launch {
            val ok = runCatching {
                val payload = buildJsonObject {
                    put("id", approvalId)
                    put("decision", decision)
                }
                val token = com.venomai.free.terminal.VenomBridgeService.authToken()
                val req = Request.Builder()
                    .url(url)
                    .apply { if (token.isNotBlank()) addHeader("Authorization", "Bearer $token") }
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            onDone?.invoke(ok)
        }
    }

    fun clearSession(sessionId: String) {
        _eventsBySession.update { it - sessionId }
        _summariesBySession.update { it - sessionId }
        clearApprovalsForSession(sessionId)
        scope.launch { db?.clearSession(sessionId) }
    }
}
