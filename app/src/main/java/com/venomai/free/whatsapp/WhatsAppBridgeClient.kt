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
import java.util.concurrent.TimeUnit

class WhatsAppBridgeClient {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    fun validateBridgeInputs(rawUrl: String, rawToken: String): String? {
        val url = rawUrl.trim().trimEnd('/')
        val token = rawToken.trim()

        if (url.isBlank()) {
            return "Render Bridge URL is required."
        }
        val parsed = url.toHttpUrlOrNull()
            ?: return "Invalid Bridge URL format. Use a full URL like https://your-bridge.onrender.com"

        if (parsed.scheme != "https" && parsed.scheme != "http") {
            return "Bridge URL must start with https://"
        }
        val host = parsed.host.lowercase()
        if (host.isBlank() || !host.contains(".") && host != "localhost") {
            return "Invalid Bridge host '$host'. Enter your real deployed Render URL."
        }
        if (url.contains("<") || url.contains(">") || host.contains("example.com")) {
            return "Placeholder URL detected. Enter your real Render Bridge URL."
        }
        if (token.isBlank()) {
            return "Bridge Auth Token is required."
        }
        if (token.length < 8) {
            return "Bridge Auth Token is too short (minimum 8 characters)."
        }
        if (token.startsWith("replace-with", ignoreCase = true) || token.contains("<")) {
            return "Placeholder Auth Token detected. Enter your real BRIDGE_AUTH_TOKEN from Render."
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
            401 -> parsedMsg ?: "Invalid Bridge Auth Token (HTTP 401 Unauthorized)."
            403 -> parsedMsg ?: "Access denied by Bridge server (HTTP 403 Forbidden)."
            404 -> parsedMsg ?: "Venom WhatsApp Bridge API not found at this URL (HTTP 404)."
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
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseError(raw, resp.code))
                }
                val obj = runCatching { JSONObject(raw) }.getOrElse {
                    throw IllegalStateException("Server did not return valid JSON. Check that this URL is your Venom WhatsApp Bridge.")
                }
                val service = obj.optString("service", "")
                val ok = obj.optBoolean("ok", false)
                if (!ok || service != WhatsAppBridgeHealth.EXPECTED_SERVICE_NAME) {
                    throw IllegalStateException(
                        "Not a valid Venom WhatsApp Bridge server (received service='${service.ifBlank { "unknown" }}')."
                    )
                }
                val dbConnected = obj.optBoolean("dbConnected", false)
                if (!dbConnected) {
                    throw IllegalStateException(
                        "Bridge server is online, but MongoDB Atlas is NOT connected. Check MONGODB_URI and 0.0.0.0/0 Network Access."
                    )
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
                val obj = runCatching { JSONObject(raw) }.getOrElse {
                    throw IllegalStateException("Invalid JSON response from /api/accounts.")
                }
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
                val accObj = obj.getJSONObject("account")
                val healthObj = obj.optJSONObject("health")
                AccountStatusResponse(
                    account = parseAccount(accObj),
                    health = parseHealth(healthObj)
                )
            }
        }
    }

    suspend fun updateAccountMasterToggle(
        baseUrl: String,
        token: String,
        accountId: String,
        masterEnabled: Boolean
    ): Result<WhatsAppAccount> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val payload = JSONObject().apply {
                put("toggles", JSONObject().apply {
                    put("masterEnabled", masterEnabled)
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
                val obj = JSONObject(raw)
                parseAccount(obj.getJSONObject("account"))
            }
        }
    }

    suspend fun setAccountPaused(
        baseUrl: String,
        token: String,
        accountId: String,
        pause: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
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

    suspend fun logoutAccount(
        baseUrl: String,
        token: String,
        accountId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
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

    suspend fun fetchLogs(
        baseUrl: String,
        token: String,
        accountId: String,
        limit: Int = 60
    ): Result<List<WhatsAppLogEntry>> = withContext(Dispatchers.IO) {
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
                val out = mutableListOf<WhatsAppLogEntry>()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    out.add(
                        WhatsAppLogEntry(
                            event = item.optString("event", "EVENT"),
                            level = item.optString("level", "info"),
                            jid = item.optString("jid").takeIf { it.isNotBlank() && it != "null" },
                            detail = item.optString("detail", ""),
                            createdAt = item.optString("createdAt", "")
                        )
                    )
                }
                out
            }
        }
    }

    suspend fun sendTestMessage(
        baseUrl: String,
        token: String,
        accountId: String,
        toPhone: String,
        message: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        runCatching {
            val payload = JSONObject().apply {
                put("to", toPhone.trim())
                put("message", message.trim())
                put("source", "APP_TEST")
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

    private fun parseAccount(obj: JSONObject): WhatsAppAccount {
        val tObj = obj.optJSONObject("toggles")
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
}
