package com.venomai.free.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import com.venomai.free.BuildConfig
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RtdbConnectionState
import com.venomai.free.data.remote.RtdbPayloadMapper
import com.venomai.free.data.remote.RtdbPublicSnapshot
import com.venomai.free.voiceguardian.VoiceGuardianUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagnosticsCollector {

    fun collect(
        context: Context,
        uiState: VenomUiState,
        voiceGuardianState: VoiceGuardianUiState
    ): DiagnosticsSnapshot {
        val nowMs = System.currentTimeMillis()
        val appCtx = context.applicationContext

        // Real hardware RAM info
        val memInfo = ActivityManager.MemoryInfo()
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.getMemoryInfo(memInfo)
        val availMemMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
        val totalMemMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)

        // Real internal storage info
        val availStorageMb = runCatching {
            val stat = StatFs(appCtx.filesDir.absolutePath)
            (stat.availableBytes / (1024L * 1024L)).coerceAtLeast(0L)
        }.getOrDefault(0L)

        // Real battery & temperature info
        val batteryIntent = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else uiState.batteryLevelPercent
        val statusInt = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = statusInt == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusInt == BatteryManager.BATTERY_STATUS_FULL || uiState.isBatteryCharging
        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val batteryTempC = if (rawTemp > 0) rawTemp / 10f else 0f

        val checks = ArrayList<DiagnosticCheckItem>()

        // 1. API Key Configuration (boolean only — never read/print key!)
        checks.add(
            DiagnosticCheckItem(
                id = "api_key",
                title = "Gemini API Key",
                value = if (uiState.settings.hasApiKey) "Configured" else "Missing",
                detail = if (uiState.isApiKeyLiveVerified) "Live verified" else if (uiState.settings.hasApiKey) "Saved encrypted (not yet live-verified)" else "Add key in Settings",
                status = when {
                    uiState.settings.hasApiKey && uiState.isApiKeyLiveVerified -> HealthStatus.HEALTHY
                    uiState.settings.hasApiKey -> HealthStatus.WARN
                    else -> HealthStatus.ISSUE
                }
            )
        )

        // 2. Firebase RTDB Sync Health
        val rtdb = uiState.rtdbState
        val syncedLabel = if (rtdb.snapshot.syncedAtMs > 0L) {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(rtdb.snapshot.syncedAtMs))
        } else {
            "Never"
        }
        checks.add(
            DiagnosticCheckItem(
                id = "rtdb_sync",
                title = "Firebase RTDB Sync",
                value = rtdb.connectionState.name,
                detail = rtdb.lastError?.let { DiagnosticsMath.redactSensitiveText(it.take(80)) }
                    ?: if (rtdb.isFromCache) "Offline cache • Last: $syncedLabel" else "Last sync: $syncedLabel",
                status = when (rtdb.connectionState) {
                    RtdbConnectionState.ONLINE_SYNCED -> HealthStatus.HEALTHY
                    RtdbConnectionState.OFFLINE_CACHED, RtdbConnectionState.SYNCING -> HealthStatus.WARN
                    RtdbConnectionState.ACCESS_DENIED, RtdbConnectionState.ERROR -> HealthStatus.ISSUE
                    RtdbConnectionState.IDLE -> HealthStatus.OFF
                }
            )
        )

        // 3. Voice Guardian / ONNX Model Health
        val vgModel = voiceGuardianState.modelStatus
        checks.add(
            DiagnosticCheckItem(
                id = "voice_guardian",
                title = "Voice Guardian & ONNX",
                value = when {
                    voiceGuardianState.isEnabled && vgModel.allModelsReady -> "Active (ONNX)"
                    voiceGuardianState.isEnabled -> "Active (MFCC)"
                    vgModel.allModelsReady -> "Models Ready (OFF)"
                    else -> "OFF"
                },
                detail = vgModel.errorMessage ?: vgModel.statusText,
                status = when {
                    vgModel.errorMessage != null -> HealthStatus.WARN
                    voiceGuardianState.isEnabled && vgModel.allModelsReady -> HealthStatus.HEALTHY
                    voiceGuardianState.isEnabled -> HealthStatus.WARN
                    else -> HealthStatus.OFF
                }
            )
        )

        // 4. Thermal Guard & Battery
        val warnC = uiState.settings.thermalWarningCelsius
        val coolC = uiState.settings.thermalAutoCoolCelsius
        checks.add(
            DiagnosticCheckItem(
                id = "thermal",
                title = "Thermal & Battery",
                value = if (batteryTempC > 0f) "${String.format(Locale.US, "%.1f", batteryTempC)}°C • $batteryPct%" else "$batteryPct%",
                detail = "Guard ${if (uiState.settings.thermalGuardEnabled) "ON ($warnC°C / $coolC°C)" else "OFF"}",
                status = when {
                    batteryTempC >= coolC -> HealthStatus.ISSUE
                    batteryTempC >= warnC || batteryPct in 1..15 -> HealthStatus.WARN
                    else -> HealthStatus.HEALTHY
                }
            )
        )

        // 5. Storage & Memory Headroom
        checks.add(
            DiagnosticCheckItem(
                id = "resources",
                title = "RAM & Storage",
                value = "${availMemMb}MB RAM • ${availStorageMb}MB disk",
                detail = "Total RAM: ${totalMemMb}MB",
                status = when {
                    availStorageMb in 1..250 || availMemMb in 1..250 -> HealthStatus.ISSUE
                    availStorageMb in 251..600 || availMemMb in 251..500 -> HealthStatus.WARN
                    else -> HealthStatus.HEALTHY
                }
            )
        )

        // 6. Live Audio & Latency
        val tel = uiState.telemetry
        checks.add(
            DiagnosticCheckItem(
                id = "audio_pipeline",
                title = "Live Audio Pipeline",
                value = if (tel.handshakeLatencyMs > 0) "${tel.handshakeLatencyMs}ms handshake" else uiState.connectionState.name,
                detail = "AEC=${if (tel.aecActive) "ON" else "OFF"} NS=${if (tel.nsActive) "ON" else "OFF"} AGC=${if (tel.agcActive) "ON" else "OFF"}",
                status = when {
                    tel.handshakeLatencyMs in 1..2500 -> HealthStatus.HEALTHY
                    tel.handshakeLatencyMs > 2500 -> HealthStatus.WARN
                    else -> HealthStatus.OFF
                }
            )
        )

        // 7. Kotlinx Serialization / R8 Release Self-Check
        val r8Ok = runCatching {
            val encoded = RtdbPayloadMapper.encodeSnapshot(RtdbPublicSnapshot(syncedAtMs = 42L))
            val decoded = RtdbPayloadMapper.decodeSnapshot(encoded)
            decoded?.syncedAtMs == 42L
        }.getOrDefault(false)
        checks.add(
            DiagnosticCheckItem(
                id = "r8_serialization",
                title = "Serialization Self-Test",
                value = if (r8Ok) "PASS" else "FAIL",
                detail = if (r8Ok) "RtdbPublicSnapshot JSON round-trip verified" else "ProGuard/R8 serializer mismatch",
                status = if (r8Ok) HealthStatus.HEALTHY else HealthStatus.ISSUE
            )
        )

        // 8. Recent App Error Log Count
        val errorLogCount = uiState.logs.count { it.isError }
        checks.add(
            DiagnosticCheckItem(
                id = "error_logs",
                title = "Session Logs & Data",
                value = "$errorLogCount error(s)",
                detail = "${uiState.memories.size} memories • ${uiState.transcripts.size} msgs • ${uiState.logs.size} logs",
                status = when {
                    errorLogCount == 0 -> HealthStatus.HEALTHY
                    errorLogCount <= 3 -> HealthStatus.WARN
                    else -> HealthStatus.ISSUE
                }
            )
        )

        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val healthScore = DiagnosticsMath.computeHealthScore(checks)
        val report = DiagnosticsMath.buildRedactedReport(
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            androidRelease = Build.VERSION.RELEASE ?: "?",
            sdkInt = Build.VERSION.SDK_INT,
            deviceModel = deviceModel,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempC = batteryTempC,
            availableMemoryMb = availMemMb,
            totalMemoryMb = totalMemMb,
            availableStorageMb = availStorageMb,
            healthScorePercent = healthScore,
            checks = checks
        )

        return DiagnosticsSnapshot(
            capturedAtMs = nowMs,
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            androidRelease = Build.VERSION.RELEASE ?: "?",
            sdkInt = Build.VERSION.SDK_INT,
            deviceModel = deviceModel,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempC = batteryTempC,
            availableMemoryMb = availMemMb,
            totalMemoryMb = totalMemMb,
            availableStorageMb = availStorageMb,
            healthScorePercent = healthScore,
            checks = checks,
            redactedReport = report
        )
    }
}
