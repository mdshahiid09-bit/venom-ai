package com.venomai.free.whatsapp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun cleanBase(url: String): String = url.trim().trimEnd('/')

    private fun parseError(body: String, code: Int): String {
        return runCatching {
            val obj = JSONObject(body)
            obj.optString("error").ifBlank { "HTTP $code" }
        }.getOrElse { "HTTP $code: ${body.take(140)}" }
    }

    suspend fun checkHealth(baseUrl: String): Result<WhatsAppBridgeHealth> = withContext(Dispatchers.IO) {
        val base = cleanBase(baseUrl)
        if (base.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Bridge URL is empty."))
        }
        runCatching {
            val req = Request.Builder()
                .url("$base/health")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseError(raw, resp.code))
                }
                val obj = JSONObject(raw)
                WhatsAppBridgeHealth(
                    ok = obj.optBoolean("ok", false),
                    status = obj.optString("status", "unknown"),
                    dbConnected = obj.optBoolean("dbConnected", false),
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
        runCatching {
            val url = if (userId.isNotBlank()) "$base/api/accounts?userId=$userId" else "$base/api/accounts"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${token.trim()}")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseError(raw, resp.code))
                val obj = JSONObject(raw)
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
                WhatsAppPairingSession(
                    accountId = obj.optString("accountId"),
                    phoneNumber = obj.optString("phoneNumber"),
                    pairingCode = obj.optString("pairingCode"),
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
            score = obj.optInt("score", 100),
            status = obj.optString("status", "HEALTHY"),
            sentLastMinute = obj.optInt("sentLastMinute", 0),
            maxPerMinute = obj.optInt("maxPerMinute", 6),
            sentLastDay = obj.optInt("sentLastDay", 0),
            maxPerDay = obj.optInt("maxPerDay", 150),
            throttledEvents = obj.optInt("throttledEvents", 0)
        )
    }
}
