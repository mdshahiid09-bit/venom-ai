package com.venomai.free.whatsapp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WhatsAppBridgeClient {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    fun validateBridgeInputs(rawUrl: String, rawToken: String): String? {
        val url = rawUrl.trim().trimEnd('/')
        val token = rawToken.trim()

        if (url.isBlank()) {
            return "WhatsApp Automation server URL is not configured yet by Admin."
        }
        val parsed = url.toHttpUrlOrNull()
            ?: return "Invalid Bridge URL format configured in Admin Panel."

        if (parsed.scheme != "https" && parsed.scheme != "http") {
            return "Bridge URL must start with https://"
        }
        val host = parsed.host.lowercase()
        if (host.isBlank() || (!host.contains(".") && host != "localhost")) {
            return "Invalid Bridge host '$host'."
        }
        if (url.contains("<") || url.contains(">") || host.contains("example.com")) {
            return "Placeholder Bridge URL detected in configuration."
        }
        if (token.isBlank()) {
            return "Bridge Auth Token is not configured yet by Admin."
        }
        if (token.length < 8) {
            return "Bridge Auth Token is too short (minimum 8 characters)."
        }
        if (token.startsWith("replace-with", ignoreCase = true) || token.contains("<")) {
            return "Placeholder Bridge Auth Token detected."
        }
        return null
    }

    private fun cleanBase(url: String): String = url.trim().trimEnd('/')

    private fun parseError(body: String, code: Int): String {
        val parsedMsg = runCatching {
            val obj = JSONObject(body)
            obj.optString("error").takeIf { it.isNotBlank() }
        }.getOrNull()

        return when (code) {
            401 -> parsedMsg ?: "Bridge authentication failed (HTTP 401 Unauthorized)."
            403 -> parsedMsg ?: "Action blocked by Admin or permissions (HTTP 403)."
            404 -> parsedMsg ?: "WhatsApp Bridge endpoint not found (HTTP 404)."
            502, 503, 504 -> parsedMsg ?: "Bridge server is waking up or unavailable (HTTP $code). Retry in 20 seconds."
            else -> parsedMsg ?: "Bridge request failed (HTTP $code)."
        }
    }

    suspend fun checkHealth(baseUrl: String): Result<WhatsAppBridgeHealth> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        val parsedUrl = "$base/health".toHttpUrlOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Bridge URL format."))

        runCatching {
            val req = Request.Builder()
                .url(parsedUrl)
                .header("Cache-Control", "no-cache")
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                val obj = runCatching { JSONObject(raw) }.getOrElse {
                    throw IllegalStateException("Server did not return valid JSON on /health.")
                }
                val service = obj.optString("service", "")
                val ok = obj.optBoolean("ok", false)
                if (!ok || service != WhatsAppBridgeHealth.EXPECTED_SERVICE_NAME) {
                    throw IllegalStateException(
                        "Not a valid Venom WhatsApp Bridge server (service='${service.ifBlank { "unknown" }}')."
                    )
                }
                if (!obj.optBoolean("dbConnected", false)) {
                    throw IllegalStateException("Bridge server is online, but MongoDB Atlas is not connected.")
                }
                WhatsAppBridgeHealth(
                    ok = true,
                    service = service,
                    status = obj.optString("status", "alive"),
                    dbConnected = true,
                    authVerified = false,
                    activeSessions = obj.optInt("activeSessions", 0),
                    uptimeSec = obj.optLong("uptimeSec", 0L)
                )
            }
        }
    }

    data class AccountsListResponse(
        val killSwitch: Boolean,
        val accounts: List<WhatsAppAccount>
    )

    suspend fun fetchAccounts(
        baseUrl: String,
        token: String,
        userId: String
    ): Result<AccountsListResponse> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        val url = if (userId.isNotBlank()) "$base/api/accounts?userId=$userId" else "$base/api/accounts"
        val parsedUrl = url.toHttpUrlOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Bridge URL."))

        runCatching {
            val req = Request.Builder()
                .url(parsedUrl)
                .header("Authorization", "Bearer ${token.trim()}")
                .header("Cache-Control", "no-cache")
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                val obj = JSONObject(raw)
                if (!obj.optBoolean("ok", false)) {
                    throw IllegalStateException(obj.optString("error").ifBlank { "Bridge rejected request." })
                }
                val arr = obj.optJSONArray("accounts") ?: JSONArray()
                val list = mutableListOf<WhatsAppAccount>()
                for (i in 0 until arr.length()) {
                    list.add(parseAccount(arr.getJSONObject(i)))
                }
                AccountsListResponse(
                    killSwitch = obj.optBoolean("killSwitch", false),
                    accounts = list
                )
            }
        }
    }

    suspend fun requestPairingCode(
        baseUrl: String,
        token: String,
        userId: String,
        label: String,
        phoneNumber: String,
        plan: String
    ): Result<WhatsAppPairingSession> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val payload = JSONObject().apply {
                put("userId", userId)
                put("label", label.trim().ifBlank { "My WhatsApp" })
                put("phoneNumber", phoneNumber.trim())
                put("plan", plan.uppercase())
            }
            val req = Request.Builder()
                .url("$base/api/accounts/pair")
                .header("Authorization", "Bearer ${token.trim()}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                val obj = JSONObject(raw)
                val code = obj.optString("pairingCode").trim()
                val accountId = obj.optString("accountId").trim()
                if (code.isBlank() || accountId.isBlank()) {
                    throw IllegalStateException("Bridge did not return a valid 8-digit pairing code.")
                }
                WhatsAppPairingSession(
                    accountId = accountId,
                    phoneNumber = obj.optString("phoneNumber"),
                    pairingCode = code,
                    status = obj.optString("status", "PAIRING"),
                    isPolling = true
                )
            }
        }
    }

    data class AccountStatusResponse(
        val account: WhatsAppAccount,
        val health: WhatsAppAntiBanHealth
    )

    suspend fun fetchAccountStatus(
        baseUrl: String,
        token: String,
        accountId: String
    ): Result<AccountStatusResponse> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$base/api/accounts/$accountId/status")
                .header("Authorization", "Bearer ${token.trim()}")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                val obj = JSONObject(raw)
                AccountStatusResponse(
                    account = parseAccount(obj.getJSONObject("account")),
                    health = parseHealth(obj.optJSONObject("health"))
                )
            }
        }
    }

    suspend fun updateAccountConfig(
        baseUrl: String,
        token: String,
        accountId: String,
        toggles: WhatsAppToggles? = null,
        aiProvider: String? = null,
        aiModel: String? = null,
        aiApiKey: String? = null,
        persona: WhatsAppPersonaConfig? = null,
        handover: WhatsAppHandoverConfig? = null,
        filters: WhatsAppFiltersConfig? = null
    ): Result<WhatsAppAccount> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val payload = JSONObject()
            toggles?.let { t ->
                payload.put("toggles", JSONObject().apply {
                    put("masterEnabled", t.masterEnabled)
                    put("aiAutoReply", t.aiAutoReply)
                    put("smartRules", t.smartRules)
                    put("contactMemory", t.contactMemory)
                    put("humanHandover", t.humanHandover)
                    put("schedulerEnabled", t.schedulerEnabled)
                    put("crmTracking", t.crmTracking)
                    put("liveVoiceAndTranscriptSend", t.liveVoiceAndTranscriptSend)
                })
            }
            if (aiProvider != null || aiModel != null || aiApiKey != null) {
                payload.put("aiConfig", JSONObject().apply {
                    if (aiProvider != null) put("provider", aiProvider)
                    if (aiModel != null) put("model", aiModel)
                    if (!aiApiKey.isNullOrBlank()) put("apiKey", aiApiKey.trim())
                })
            }
            persona?.let { p ->
                payload.put("persona", JSONObject().apply {
                    put("systemPrompt", p.systemPrompt)
                    put("tone", p.tone)
                    put("language", p.language)
                    put("cooldownSeconds", p.cooldownSeconds)
                    put("workingHoursEnabled", p.workingHoursEnabled)
                    put("workingHoursStart", p.workingHoursStart)
                    put("workingHoursEnd", p.workingHoursEnd)
                    put("timezone", p.timezone)
                })
            }
            handover?.let { h ->
                payload.put("handoverConfig", JSONObject().apply {
                    put("enabled", h.enabled)
                    put("pauseMinutes", h.pauseMinutes)
                })
            }
            filters?.let { flt ->
                payload.put("filters", JSONObject().apply {
                    put("mode", flt.mode)
                    put("whitelist", JSONArray(flt.whitelist))
                    put("blacklist", JSONArray(flt.blacklist))
                    put("replyInGroups", flt.replyInGroups)
                    put("allowedGroups", JSONArray(flt.allowedGroups))
                    put("blockedGroups", JSONArray(flt.blockedGroups))
                })
            }

            val req = Request.Builder()
                .url("$base/api/accounts/$accountId/config")
                .header("Authorization", "Bearer ${token.trim()}")
                .patch(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                parseAccount(JSONObject(raw).getJSONObject("account"))
            }
        }
    }

    suspend fun fetchLiveAiModels(
        baseUrl: String,
        token: String,
        provider: String,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val payload = JSONObject().apply {
                put("provider", provider.lowercase())
                put("apiKey", apiKey.trim())
            }
            val req = Request.Builder()
                .url("$base/api/ai/models")
                .header("Authorization", "Bearer ${token.trim()}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                val arr = JSONObject(raw).optJSONArray("models") ?: JSONArray()
                (0 until arr.length()).map { arr.getString(it) }
            }
        }
    }

    suspend fun setAccountPaused(baseUrl: String, token: String, accountId: String, pause: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            val endpoint = if (pause) "pause" else "resume"
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/$endpoint")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                    JSONObject(raw).optString("status", if (pause) "PAUSED" else "ONLINE")
                }
            }
        }

    suspend fun logoutAccount(baseUrl: String, token: String, accountId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/logout")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                }
            }
        }

    // ---- SMART RULES (Screen 3) ----
    suspend fun fetchRules(baseUrl: String, token: String, accountId: String): Result<List<WhatsAppSmartRule>> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/rules")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                    val arr = JSONObject(raw).optJSONArray("rules") ?: JSONArray()
                    (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        WhatsAppSmartRule(
                            ruleId = o.optString("ruleId"),
                            name = o.optString("name"),
                            type = o.optString("type"),
                            pattern = o.optString("pattern"),
                            replyText = o.optString("replyText"),
                            enabled = o.optBoolean("enabled", true),
                            priority = o.optInt("priority", 100),
                            hitCount = o.optInt("hitCount", 0)
                        )
                    }
                }
            }
        }

    suspend fun createRule(
        baseUrl: String,
        token: String,
        accountId: String,
        name: String,
        type: String,
        pattern: String,
        replyText: String,
        priority: Int = 50
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val payload = JSONObject().apply {
                put("name", name.trim().ifBlank { "$type rule" })
                put("type", type.lowercase())
                put("pattern", pattern.trim())
                put("replyText", replyText.trim())
                put("priority", priority)
                put("enabled", true)
            }
            val req = Request.Builder()
                .url("$base/api/accounts/$accountId/rules")
                .header("Authorization", "Bearer ${token.trim()}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
            }
        }
    }

    suspend fun toggleRule(baseUrl: String, token: String, accountId: String, ruleId: String, enabled: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val payload = JSONObject().apply { put("enabled", enabled) }
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/rules/$ruleId")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .patch(payload.toString().toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                }
            }
        }

    suspend fun deleteRule(baseUrl: String, token: String, accountId: String, ruleId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/rules/$ruleId")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .delete()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                }
            }
        }

    // ---- CONTACT MEMORY & CRM (Screens 4 & 8) ----
    suspend fun fetchMemories(baseUrl: String, token: String, accountId: String): Result<List<WhatsAppContactMemory>> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/memories?limit=100")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                    val arr = JSONObject(raw).optJSONArray("memories") ?: JSONArray()
                    (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        WhatsAppContactMemory(
                            jid = o.optString("jid"),
                            name = o.optString("name", ""),
                            phone = o.optString("phone", ""),
                            facts = jsonArrayToList(o.optJSONArray("facts")),
                            pinnedNotes = jsonArrayToList(o.optJSONArray("pinnedNotes")),
                            leadStage = o.optString("leadStage", "NEW"),
                            leadValue = o.optString("leadValue", ""),
                            followUpAt = o.optString("followUpAt", "").takeIf { it != "null" }.orEmpty(),
                            lastMessageText = o.optString("lastMessageText", ""),
                            lastInteractionAt = o.optString("lastInteractionAt", ""),
                            manualPauseUntil = o.optString("manualPauseUntil", "").takeIf { it != "null" }.orEmpty()
                        )
                    }
                }
            }
        }

    suspend fun updateMemory(
        baseUrl: String,
        token: String,
        accountId: String,
        jid: String,
        name: String? = null,
        facts: List<String>? = null,
        pinnedNotes: List<String>? = null,
        leadStage: String? = null,
        leadValue: String? = null,
        followUpAt: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val encJid = URLEncoder.encode(jid, "UTF-8")
            val payload = JSONObject().apply {
                if (name != null) put("name", name)
                if (facts != null) put("facts", JSONArray(facts))
                if (pinnedNotes != null) put("pinnedNotes", JSONArray(pinnedNotes))
                if (leadStage != null) put("leadStage", leadStage)
                if (leadValue != null) put("leadValue", leadValue)
                if (followUpAt != null) put("followUpAt", followUpAt)
            }
            val req = Request.Builder()
                .url("$base/api/accounts/$accountId/memories/$encJid")
                .header("Authorization", "Bearer ${token.trim()}")
                .patch(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
            }
        }
    }

    suspend fun deleteMemory(baseUrl: String, token: String, accountId: String, jid: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val encJid = URLEncoder.encode(jid, "UTF-8")
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/memories/$encJid")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .delete()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                }
            }
        }

    // ---- SCHEDULER & SAFE BROADCAST (Screen 5) ----
    suspend fun fetchSchedules(baseUrl: String, token: String, accountId: String): Result<List<WhatsAppScheduleJob>> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/schedules")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                    val arr = JSONObject(raw).optJSONArray("schedules") ?: JSONArray()
                    (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        WhatsAppScheduleJob(
                            scheduleId = o.optString("scheduleId"),
                            recipients = jsonArrayToList(o.optJSONArray("recipients")),
                            message = o.optString("message"),
                            minDelaySec = o.optInt("minDelaySec", 12),
                            maxDelaySec = o.optInt("maxDelaySec", 25),
                            status = o.optString("status", "PENDING"),
                            sentCount = o.optInt("sentCount", 0),
                            failedCount = o.optInt("failedCount", 0),
                            nextRunAt = o.optString("nextRunAt", "")
                        )
                    }
                }
            }
        }

    suspend fun createSchedule(
        baseUrl: String,
        token: String,
        accountId: String,
        recipients: List<String>,
        message: String,
        minDelaySec: Int = 12,
        maxDelaySec: Int = 25
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val payload = JSONObject().apply {
                put("recipients", JSONArray(recipients))
                put("message", message.trim())
                put("minDelaySec", minDelaySec.coerceAtLeast(10))
                put("maxDelaySec", maxDelaySec.coerceAtLeast(minDelaySec.coerceAtLeast(10)))
            }
            val req = Request.Builder()
                .url("$base/api/accounts/$accountId/schedules")
                .header("Authorization", "Bearer ${token.trim()}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
            }
        }
    }

    suspend fun deleteSchedule(baseUrl: String, token: String, accountId: String, scheduleId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/schedules/$scheduleId")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .delete()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                }
            }
        }

    // ---- LOGS & TEST SEND ----
    suspend fun fetchLogs(baseUrl: String, token: String, accountId: String, limit: Int = 60): Result<List<WhatsAppLogEntry>> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/logs?limit=$limit")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                    val arr = JSONObject(raw).optJSONArray("logs") ?: JSONArray()
                    (0 until arr.length()).map { i ->
                        val item = arr.getJSONObject(i)
                        WhatsAppLogEntry(
                            event = item.optString("event", "EVENT"),
                            level = item.optString("level", "info"),
                            jid = item.optString("jid").takeIf { it.isNotBlank() && it != "null" },
                            detail = item.optString("detail", ""),
                            createdAt = item.optString("createdAt", "")
                        )
                    }
                }
            }
        }

    suspend fun deleteAccount(baseUrl: String, token: String, accountId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .delete()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                }
            }
        }

    suspend fun sendTestMessage(baseUrl: String, token: String, accountId: String, toPhone: String, message: String): Result<String> =
        sendGatewayMessage(baseUrl, token, accountId, toPhone, message, "APP_TEST")

    suspend fun sendGatewayMessage(
        baseUrl: String,
        token: String,
        accountId: String,
        toPhone: String,
        message: String,
        source: String
    ): Result<String> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val payload = JSONObject().apply {
                    put("to", toPhone.trim())
                    put("message", message.trim())
                    put("source", source)
                }
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/send")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                    JSONObject(raw).optString("jid", toPhone)
                }
            }
        }

    suspend fun fetchRecentChats(
        baseUrl: String,
        token: String,
        accountId: String,
        limit: Int = 8
    ): Result<List<String>> =
        withContext(Dispatchers.IO) {
            val base = cleanBase(baseUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$base/api/accounts/$accountId/chats?limit=$limit")
                    .header("Authorization", "Bearer ${token.trim()}")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                    val arr = JSONObject(raw).optJSONArray("chats") ?: JSONArray()
                    (0 until arr.length()).map { i ->
                        val item = arr.getJSONObject(i)
                        val name = item.optString("name").ifBlank { "+${item.optString("phone")}" }
                        val lastMsg = item.optString("lastMessageText").ifBlank { "(no text)" }
                        "$name: ${lastMsg.take(80)}"
                    }
                }
            }
        }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optString(i).takeIf { it.isNotBlank() && it != "null" }
        }
    }

    private fun parseAccount(obj: JSONObject): WhatsAppAccount {
        val tObj = obj.optJSONObject("toggles")
        val aiObj = obj.optJSONObject("aiConfig")
        val pObj = obj.optJSONObject("persona")
        val hObj = obj.optJSONObject("handoverConfig")
        val fObj = obj.optJSONObject("filters")
        val sObj = obj.optJSONObject("stats")
        return WhatsAppAccount(
            accountId = obj.optString("accountId"),
            label = obj.optString("label", "WhatsApp"),
            phoneNumber = obj.optString("phoneNumber", ""),
            status = obj.optString("status", "OFFLINE"),
            plan = obj.optString("plan", "FREE"),
            paused = obj.optBoolean("paused", false),
            lastPairingCode = obj.optString("lastPairingCode").takeIf { it.isNotBlank() && it != "null" },
            lastError = obj.optString("lastError").takeIf { it.isNotBlank() && it != "null" },
            toggles = WhatsAppToggles(
                masterEnabled = tObj?.optBoolean("masterEnabled", true) ?: true,
                aiAutoReply = tObj?.optBoolean("aiAutoReply", true) ?: true,
                smartRules = tObj?.optBoolean("smartRules", true) ?: true,
                contactMemory = tObj?.optBoolean("contactMemory", true) ?: true,
                humanHandover = tObj?.optBoolean("humanHandover", true) ?: true,
                schedulerEnabled = tObj?.optBoolean("schedulerEnabled", true) ?: true,
                crmTracking = tObj?.optBoolean("crmTracking", true) ?: true,
                liveVoiceAndTranscriptSend = tObj?.optBoolean("liveVoiceAndTranscriptSend", true) ?: true
            ),
            aiConfig = WhatsAppAiConfig(
                provider = aiObj?.optString("provider", "groq") ?: "groq",
                model = aiObj?.optString("model", "") ?: "",
                hasApiKey = aiObj?.optBoolean("hasApiKey", false) ?: false
            ),
            persona = WhatsAppPersonaConfig(
                systemPrompt = pObj?.optString("systemPrompt", "") ?: "",
                tone = pObj?.optString("tone", "Friendly & Professional") ?: "Friendly & Professional",
                language = pObj?.optString("language", "Hinglish / Auto-match user") ?: "Hinglish / Auto-match user",
                cooldownSeconds = pObj?.optInt("cooldownSeconds", 15) ?: 15,
                workingHoursEnabled = pObj?.optBoolean("workingHoursEnabled", false) ?: false,
                workingHoursStart = pObj?.optString("workingHoursStart", "09:00") ?: "09:00",
                workingHoursEnd = pObj?.optString("workingHoursEnd", "21:00") ?: "21:00",
                timezone = pObj?.optString("timezone", "Asia/Kolkata") ?: "Asia/Kolkata"
            ),
            handoverConfig = WhatsAppHandoverConfig(
                enabled = hObj?.optBoolean("enabled", true) ?: true,
                pauseMinutes = hObj?.optInt("pauseMinutes", 30) ?: 30
            ),
            filters = WhatsAppFiltersConfig(
                mode = fObj?.optString("mode", "blacklist") ?: "blacklist",
                whitelist = jsonArrayToList(fObj?.optJSONArray("whitelist")),
                blacklist = jsonArrayToList(fObj?.optJSONArray("blacklist")),
                replyInGroups = fObj?.optBoolean("replyInGroups", false) ?: false,
                allowedGroups = jsonArrayToList(fObj?.optJSONArray("allowedGroups")),
                blockedGroups = jsonArrayToList(fObj?.optJSONArray("blockedGroups"))
            ),
            totalIncoming = sObj?.optInt("totalIncoming", 0) ?: 0,
            totalAutoReplies = sObj?.optInt("totalAutoReplies", 0) ?: 0,
            totalManualSends = sObj?.optInt("totalManualSends", 0) ?: 0
        )
    }

    private fun parseHealth(obj: JSONObject?): WhatsAppAntiBanHealth {
        if (obj == null) return WhatsAppAntiBanHealth()
        return WhatsAppAntiBanHealth(
            score = obj.optInt("score", 0),
            status = obj.optString("status", "UNKNOWN"),
            sentLastMinute = obj.optInt("sentLastMinute", 0),
            maxPerMinute = obj.optInt("maxPerMinute", 6),
            sentLastDay = obj.optInt("sentLastDay", 0),
            maxPerDay = obj.optInt("maxPerDay", 150),
            throttledEvents = obj.optInt("throttledEvents", 0)
        )
    }

    suspend fun deleteGatewayMessage(
        baseUrl: String,
        token: String,
        accountId: String,
        toPhone: String,
        messageId: String = "",
        deleteForEveryone: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        val url = "$base/api/v1/accounts/${URLEncoder.encode(accountId, "UTF-8")}/delete-message"
        val payload = JSONObject().apply {
            put("to", toPhone.filter { it.isDigit() })
            if (messageId.isNotBlank()) put("messageId", messageId)
            put("deleteForEveryone", deleteForEveryone)
        }
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${token.trim()}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(body, resp.code))
                val obj = runCatching { JSONObject(body) }.getOrNull()
                obj?.optString("message").takeIf { !it.isNullOrBlank() }
                    ?: "Message deleted for everyone on WhatsApp."
            }
        }
    }

    suspend fun blockContact(
        baseUrl: String,
        token: String,
        accountId: String,
        phoneDigits: String,
        ownerApproved: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!ownerApproved) {
            return@withContext Result.failure(IllegalStateException("Owner approval is mandatory before blocking any WhatsApp contact."))
        }
        val base = cleanBase(baseUrl)
        val url = "$base/api/v1/accounts/${URLEncoder.encode(accountId, "UTF-8")}/block-contact"
        val payload = JSONObject().apply {
            put("phone", phoneDigits.filter { it.isDigit() })
            put("ownerApproved", true)
        }
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${token.trim()}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(body, resp.code))
                "Contact +${phoneDigits.filter { it.isDigit() }} blocked after Owner approval."
            }
        }
    }
}
