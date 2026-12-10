package com.venomai.free.antigravity.runtime

import android.content.Context
import com.venomai.free.antigravity.AntigravityModelOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

data class BridgeAccountEntry(
    val email: String,
    val name: String = "",
    val tier: String = "",
    val active: Boolean = false
)

data class BridgeQuotaEntry(
    val modelId: String,
    val label: String,
    val remainingPercent: Int,
    val resetTime: String = "",
    val detail: String = ""
)

data class BridgeStatusSnapshot(
    val bridgeOnline: Boolean = false,
    val hubOnline: Boolean = false,
    val agyCliInstalled: Boolean = false,
    val bridgePort: Int = 1234,
    val hubPort: Int = 1235,
    val version: String = "",
    val statusMessage: String = "Bridge stopped",
    val rawDiag: String = ""
)

data class BridgeLoginUrlResult(
    val success: Boolean,
    val url: String = "",
    val message: String = ""
)

data class BridgeOperationResult(
    val success: Boolean,
    val message: String,
    val rawJson: String = ""
)

/**
 * Manages the bundled libagy_ide_bridge.so (Go ARM64 Android ELF) local server
 * on 127.0.0.1:1234 + AGY Hub supervisor on 127.0.0.1:1235.
 */
class AntigravityBridgeClient(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var bridgeProcess: Process? = null

    @Volatile
    private var securityToken: String = generate12CharToken()

    val bridgePort: Int = 1234
    val hubPort: Int = 1235

    private val logs = CopyOnWriteArrayList<String>()

    fun getLogs(): List<String> = logs.toList()

    private fun appendLog(line: String) {
        val clean = line.trimEnd()
        if (clean.isBlank()) return
        logs.add(clean)
        while (logs.size > 160) {
            logs.removeAt(0)
        }
    }

    fun isProcessAlive(): Boolean {
        val p = bridgeProcess ?: return false
        return runCatching { p.isAlive }.getOrDefault(false)
    }

    suspend fun startBridge(context: Context, workspaceDir: File): BridgeOperationResult = withContext(Dispatchers.IO) {
        // Check if already listening
        val existing = fetchStatusSnapshot()
        if (existing.bridgeOnline) {
            return@withContext BridgeOperationResult(
                success = true,
                message = "AGY IDE Bridge already online on 127.0.0.1:$bridgePort"
            )
        }

        val nativeDir = context.applicationInfo.nativeLibraryDir
        val binFile = File(nativeDir, "libagy_ide_bridge.so")
        if (!binFile.exists()) {
            val msg = "Bundled libagy_ide_bridge.so not found in $nativeDir. Rebuild APK with extractNativeLibs=true."
            appendLog("[Bridge] $msg")
            return@withContext BridgeOperationResult(success = false, message = msg)
        }
        if (!binFile.canExecute()) {
            runCatching { binFile.setExecutable(true, false) }
        }

        workspaceDir.mkdirs()
        val homeDir = File(context.filesDir, "agy_home").apply { mkdirs() }
        val configDir = File(homeDir, ".config").apply { mkdirs() }
        val localBinDir = File(homeDir, ".local/bin").apply { mkdirs() }
        val agyBinDir = File(homeDir, ".antigravity/bin").apply { mkdirs() }
        val tmpDir = File(context.cacheDir, "agy_tmp").apply { mkdirs() }

        val pathValue = listOf(
            localBinDir.absolutePath,
            agyBinDir.absolutePath,
            "/data/data/com.termux/files/home/.local/bin",
            "/data/data/com.termux/files/usr/bin",
            "/system/bin",
            "/system/xbin"
        ).joinToString(":")

        val cmd = listOf(
            binFile.absolutePath,
            "--bind", "127.0.0.1",
            "--port", bridgePort.toString(),
            "--hub-port", hubPort.toString(),
            "--dir", workspaceDir.absolutePath,
            "--token", securityToken,
            "-f"
        )

        appendLog("[Bridge] Starting: ${binFile.name} --port $bridgePort --hub-port $hubPort -f")

        return@withContext runCatching {
            val pb = ProcessBuilder(cmd)
                .directory(workspaceDir)
                .redirectErrorStream(true)
            pb.environment().apply {
                put("HOME", homeDir.absolutePath)
                put("XDG_CONFIG_HOME", configDir.absolutePath)
                put("TMPDIR", tmpDir.absolutePath)
                put("PATH", pathValue)
            }
            val proc = pb.start()
            bridgeProcess = proc

            // Stream stdout/stderr asynchronously
            Thread {
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        var line: String? = reader.readLine()
                        while (line != null) {
                            appendLog(line)
                            line = reader.readLine()
                        }
                    }
                }
            }.apply { isDaemon = true }.start()

            // Wait up to ~4.5 seconds for HTTP listener
            var ready = false
            repeat(15) {
                if (!proc.isAlive) return@repeat
                delay(300)
                if (fetchStatusSnapshot().bridgeOnline) {
                    ready = true
                    return@repeat
                }
            }

            if (ready) {
                BridgeOperationResult(true, "AGY IDE Bridge online on 127.0.0.1:$bridgePort")
            } else if (!proc.isAlive) {
                val exit = runCatching { proc.exitValue() }.getOrDefault(-1)
                BridgeOperationResult(false, "AGY IDE Bridge exited (code $exit). Check Bridge Logs.")
            } else {
                BridgeOperationResult(true, "AGY IDE Bridge started; initializing...")
            }
        }.getOrElse { err ->
            val msg = "Failed to launch libagy_ide_bridge.so: ${err.message}"
            appendLog("[Bridge] $msg")
            BridgeOperationResult(false, msg)
        }
    }

    suspend fun stopBridge() = withContext(Dispatchers.IO) {
        runCatching {
            postJson("/api/shutdown", "{}")
        }
        delay(200)
        runCatching { bridgeProcess?.destroy() }
        bridgeProcess = null
        appendLog("[Bridge] Stopped.")
    }

    suspend fun fetchStatusSnapshot(): BridgeStatusSnapshot = withContext(Dispatchers.IO) {
        val infoResp = getJson("/api/info")
        val statusResp = getJson("/api/status")
        val diagResp = getJson("/api/agy/hub/diag")

        if (infoResp == null && statusResp == null) {
            return@withContext BridgeStatusSnapshot(
                bridgeOnline = false,
                statusMessage = if (isProcessAlive()) "Starting AGY IDE Bridge..." else "Bridge offline"
            )
        }

        val merged = statusResp ?: infoResp ?: JsonObject(emptyMap())
        val hubOnline = merged.bool("hubRunning", "hub_running", "hubOnline", "hub_online", "agyHubRunning")
            ?: diagResp?.bool("online", "running", "hubRunning", "hub_running")
            ?: false
        val cliInstalled = merged.bool("agyInstalled", "agy_installed", "cliInstalled", "cli_installed", "installed")
            ?: diagResp?.bool("installed", "cliInstalled", "agyInstalled")
            ?: false
        val version = merged.str("version", "version_name")
            ?: infoResp?.str("version", "version_name")
            ?: ""
        val portFromInfo = infoResp?.int("hubPort", "hub_port") ?: hubPort

        BridgeStatusSnapshot(
            bridgeOnline = true,
            hubOnline = hubOnline,
            agyCliInstalled = cliInstalled,
            bridgePort = bridgePort,
            hubPort = portFromInfo,
            version = version,
            statusMessage = buildString {
                append("Bridge Online (127.0.0.1:$bridgePort)")
                append(" • AGY Hub: ${if (hubOnline) "ONLINE" else "OFFLINE"}")
                append(" • AGY CLI: ${if (cliInstalled) "Installed" else "Not Installed"}")
            },
            rawDiag = diagResp?.toString().orEmpty()
        )
    }

    suspend fun installOrUpdateAgyCli(update: Boolean = false): BridgeOperationResult = withContext(Dispatchers.IO) {
        val path = if (update) "/api/agy/cli/update" else "/api/agy/cli/install"
        val res = postJson(path, "{}")
        val obj = res?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val ok = obj?.bool("success") ?: (res != null && !res.contains("\"error\""))
        val msg = obj?.str("message", "error") ?: res ?: "No response from bridge"
        appendLog("[AGY CLI] $msg")
        BridgeOperationResult(ok, msg, res.orEmpty())
    }

    suspend fun startLogin(): BridgeLoginUrlResult = withContext(Dispatchers.IO) {
        val raw = postJson("/api/auth/start-login", "{}") ?: getRaw("/api/auth/login-url")
        if (raw.isNullOrBlank()) {
            return@withContext BridgeLoginUrlResult(false, message = "Bridge offline or /api/auth/start-login failed.")
        }
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
        val url = obj?.str("url", "loginUrl", "login_url", "authUrl", "auth_url").orEmpty()
        val err = obj?.str("error", "message").orEmpty()
        if (url.startsWith("http")) {
            BridgeLoginUrlResult(true, url = url, message = "Sign-in URL received from AGY Hub.")
        } else {
            BridgeLoginUrlResult(false, message = err.ifBlank { "No OAuth URL returned: $raw" })
        }
    }

    suspend fun forwardCallback(callbackUrl: String): BridgeOperationResult = withContext(Dispatchers.IO) {
        val clean = callbackUrl.trim()
        if (!clean.startsWith("http://127.0.0.1") && !clean.startsWith("http://localhost")) {
            return@withContext BridgeOperationResult(
                false,
                "Paste the full callback URL starting with http://127.0.0.1 or http://localhost"
            )
        }
        val payload = JSONObject().put("url", clean).put("callbackUrl", clean).toString()
        val raw = postJson("/api/auth/forward-callback", payload)
        if (raw.isNullOrBlank()) {
            return@withContext BridgeOperationResult(false, "Bridge did not respond to /api/auth/forward-callback")
        }
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
        val ok = obj?.bool("success") ?: !raw.contains("\"error\"")
        val msg = obj?.str("message", "error") ?: if (ok) "Callback forwarded to AGY Hub!" else raw
        BridgeOperationResult(ok, msg, raw)
    }

    suspend fun fetchAccounts(): List<BridgeAccountEntry> = withContext(Dispatchers.IO) {
        val obj = getJson("/api/agy/accounts/") ?: getJson("/api/agy/accounts") ?: return@withContext emptyList()
        val arr = obj["accounts"] as? JsonArray ?: obj["data"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val email = item.str("email", "userEmail") ?: return@mapNotNull null
            BridgeAccountEntry(
                email = email,
                name = item.str("name", "displayName", "display_name").orEmpty(),
                tier = item.str("tier", "plan", "subscription").orEmpty(),
                active = item.bool("active", "isActive", "current") ?: false
            )
        }
    }

    suspend fun fetchQuotas(refresh: Boolean = false): List<BridgeQuotaEntry> = withContext(Dispatchers.IO) {
        val rawObj = if (refresh) {
            postJson("/api/quotas/refresh", "{}")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
                ?: getJson("/api/quotas")
        } else {
            getJson("/api/quotas")
        } ?: return@withContext emptyList()

        val result = mutableListOf<BridgeQuotaEntry>()
        val candidateArray = (rawObj["quotas"] as? JsonArray)
            ?: (rawObj["models"] as? JsonArray)
            ?: (rawObj["data"] as? JsonArray)

        if (candidateArray != null) {
            candidateArray.forEach { el ->
                val item = el as? JsonObject ?: return@forEach
                val id = item.str("modelId", "model_id", "model", "id", "name") ?: "unknown"
                val label = item.str("displayName", "display_name", "label", "name") ?: id
                val fraction = item.double("remainingFraction", "remaining_fraction", "remaining")
                val pct = item.int("remainingPercent", "remaining_percent")
                    ?: fraction?.let { (it * 100.0).toInt().coerceIn(0, 100) }
                    ?: 100
                val reset = item.str("resetTime", "reset_time", "resetsAt").orEmpty()
                result.add(BridgeQuotaEntry(id, label, pct, reset))
            }
        } else {
            val mapObj = (rawObj["quotas"] as? JsonObject) ?: rawObj
            mapObj.entries.forEach { (key, value) ->
                val item = value as? JsonObject ?: return@forEach
                val fraction = item.double("remainingFraction", "remaining_fraction", "remaining")
                val pct = item.int("remainingPercent", "remaining_percent")
                    ?: fraction?.let { (it * 100.0).toInt().coerceIn(0, 100) }
                    ?: return@forEach
                val reset = item.str("resetTime", "reset_time", "resetsAt").orEmpty()
                result.add(BridgeQuotaEntry(key, item.str("displayName", "label") ?: key, pct, reset))
            }
        }
        result
    }

    suspend fun fetchModels(refresh: Boolean = false): List<AntigravityModelOption> = withContext(Dispatchers.IO) {
        val rawObj = if (refresh) {
            postJson("/api/models/refresh", "{}")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
                ?: getJson("/api/models")
        } else {
            getJson("/api/models")
        } ?: return@withContext emptyList()

        val arr = (rawObj["models"] as? JsonArray)
            ?: (rawObj["data"] as? JsonArray)
            ?: return@withContext emptyList()

        arr.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val id = item.str("id", "modelId", "model_id", "model", "name") ?: return@mapNotNull null
            val display = item.str("displayName", "display_name", "name") ?: id
            val provider = item.str("provider", "providerLabel") ?: "AGY Bridge"
            val ctx = item.int("context_length", "contextLength", "inputTokenLimit")
            val note = if (ctx != null && ctx > 0) "${ctx / 1000}K ctx • AGY Hub Live" else "AGY Hub Live Model"
            AntigravityModelOption(
                id = id,
                displayName = display,
                providerLabel = provider,
                freeQuotaNote = note
            )
        }
    }

    private fun getJson(path: String): JsonObject? {
        val raw = getRaw(path) ?: return null
        return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
    }

    private fun getRaw(path: String): String? {
        val req = Request.Builder()
            .url("http://127.0.0.1:$bridgePort$path")
            .header("Authorization", "Bearer $securityToken")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                resp.body?.string()
            }
        }.getOrNull()
    }

    private fun postJson(path: String, jsonBody: String): String? {
        val req = Request.Builder()
            .url("http://127.0.0.1:$bridgePort$path")
            .header("Authorization", "Bearer $securityToken")
            .post(jsonBody.toRequestBody(jsonMedia))
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                resp.body?.string()
            }
        }.getOrNull()
    }

    private fun JsonObject.str(vararg keys: String): String? {
        for (k in keys) {
            val v = this[k]?.jsonPrimitive?.contentOrNull
            if (!v.isNullOrBlank()) return v
        }
        return null
    }

    private fun JsonObject.bool(vararg keys: String): Boolean? {
        for (k in keys) {
            val v = this[k]?.jsonPrimitive?.booleanOrNull
            if (v != null) return v
        }
        return null
    }

    private fun JsonObject.int(vararg keys: String): Int? {
        for (k in keys) {
            val v = this[k]?.jsonPrimitive?.intOrNull
            if (v != null) return v
        }
        return null
    }

    private fun JsonObject.double(vararg keys: String): Double? {
        for (k in keys) {
            val v = this[k]?.jsonPrimitive?.doubleOrNull
            if (v != null) return v
        }
        return null
    }

    companion object {
        private const val TOKEN_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private fun generate12CharToken(): String {
            val rng = SecureRandom()
            return buildString(12) {
                repeat(12) { append(TOKEN_CHARS[rng.nextInt(TOKEN_CHARS.length)]) }
            }
        }
    }
}
