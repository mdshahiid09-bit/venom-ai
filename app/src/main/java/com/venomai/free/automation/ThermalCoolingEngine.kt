package com.venomai.free.automation

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class ThermalSeverity(val label: String) {
    NORMAL("NORMAL"),
    WARM("WARM"),
    HOT("HOT"),
    CRITICAL("CRITICAL")
}

enum class ThermalEventType {
    NONE,
    WARNING,
    CRITICAL,
    RECOVERY
}

data class ThermalActionLog(
    val timestampMs: Long,
    val summary: String
)

data class ThermalSnapshot(
    val tempCelsius: Float = 0f,
    val isCharging: Boolean = false,
    val thermalStatusCode: Int = 0,
    val thermalStatusAvailable: Boolean = false,
    val thermalStatusLabel: String = "Unavailable",
    val thermalHeadroom: Float? = null,
    val severity: ThermalSeverity = ThermalSeverity.NORMAL,
    val coolDownActive: Boolean = false,
    val lastActionSummary: String = "Monitoring normally",
    val updatedAtMs: Long = 0L
)

/**
 * Pure-Kotlin thermal evaluation logic with injectable readings for deterministic unit tests.
 */
object ThermalGuardEvaluator {
    const val RECOVERY_HYSTERESIS_C = 1.5f

    fun classifySeverity(
        batteryTempC: Float,
        warningCelsius: Float,
        autoCoolCelsius: Float,
        thermalStatusCode: Int = 0
    ): ThermalSeverity {
        if (thermalStatusCode >= 4 || batteryTempC >= (autoCoolCelsius + 2f)) {
            return ThermalSeverity.CRITICAL
        }
        if (thermalStatusCode >= 3 || batteryTempC >= autoCoolCelsius) {
            return ThermalSeverity.HOT
        }
        if (thermalStatusCode >= 1 || batteryTempC >= warningCelsius) {
            return ThermalSeverity.WARM
        }
        return ThermalSeverity.NORMAL
    }

    fun evaluateTransition(
        previousSeverity: ThermalSeverity,
        currentSeverity: ThermalSeverity,
        batteryTempC: Float,
        warningCelsius: Float
    ): ThermalEventType {
        return when {
            currentSeverity == ThermalSeverity.CRITICAL && previousSeverity != ThermalSeverity.CRITICAL ->
                ThermalEventType.CRITICAL
            (currentSeverity == ThermalSeverity.HOT || currentSeverity == ThermalSeverity.WARM) &&
                previousSeverity == ThermalSeverity.NORMAL ->
                ThermalEventType.WARNING
            currentSeverity == ThermalSeverity.NORMAL &&
                previousSeverity != ThermalSeverity.NORMAL &&
                batteryTempC <= (warningCelsius - RECOVERY_HYSTERESIS_C) ->
                ThermalEventType.RECOVERY
            else -> ThermalEventType.NONE
        }
    }

    fun shouldFireAlert(
        lastAlertAtMs: Long,
        nowMs: Long,
        cooldownMs: Long
    ): Boolean = lastAlertAtMs <= 0L || (nowMs - lastAlertAtMs) >= cooldownMs

    fun formatHeadroom(headroom: Float?): String {
        if (headroom == null || headroom.isNaN() || headroom.isInfinite() || headroom < 0f) {
            return "Unavailable"
        }
        return String.format(Locale.ENGLISH, "%.2f", headroom)
    }

    fun decideLinuxStopAction(
        stopRequested: Boolean,
        serviceRunning: Boolean,
        activeBuildRunning: Boolean
    ): String {
        if (!stopRequested) return "disabled"
        if (!serviceRunning) return "idle"
        if (activeBuildRunning) return "skipped_active_build"
        return "stop"
    }
}

/**
 * Real, compliant Android thermal & cooling guard using BatteryManager temperature,
 * PowerManager.getCurrentThermalStatus() (API 29+), and PowerManager.getThermalHeadroom() (API 30+).
 * Only controls Venom-owned workloads (Screen Vision capture & idle Built-In Linux Engine).
 * Never claims physical CPU cooling and never uses Android Local TTS.
 */
object ThermalCoolingEngine {

    private const val ALERT_COOLDOWN_MS = 10 * 60_000L
    private const val MAX_HISTORY_ITEMS = 12
    const val CHANNEL_THERMAL_GUARD = "venom_thermal_guard_channel"
    private const val NOTIF_ID_WARNING = 4501
    private const val NOTIF_ID_COOL_REPORT = 4502

    @Volatile
    var screenVisionThermalPaused: Boolean = false

    @Volatile
    private var lastAlertSpokenAtMs: Long = 0L

    @Volatile
    private var lastNotificationAtMs: Long = 0L

    @Volatile
    private var lastEvaluatedSeverity: ThermalSeverity = ThermalSeverity.NORMAL

    @Volatile
    private var lastCoolActionSummary: String = "Monitoring normally"

    private val _snapshot = MutableStateFlow(ThermalSnapshot())
    val snapshot: StateFlow<ThermalSnapshot> = _snapshot.asStateFlow()

    private val _actionHistory = MutableStateFlow<List<ThermalActionLog>>(emptyList())
    val actionHistory: StateFlow<List<ThermalActionLog>> = _actionHistory.asStateFlow()

    fun readSnapshot(
        context: Context,
        warningCelsius: Float = 40f,
        autoCoolCelsius: Float = 43f
    ): ThermalSnapshot {
        val appCtx = context.applicationContext
        val intent = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = if (rawTemp > 0) rawTemp / 10f else 0f
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null
        val thermalCode = if (thermalAvailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }.getOrDefault(0)
        } else {
            0
        }

        val headroom: Float? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pm != null) {
            runCatching {
                val raw = pm.getThermalHeadroom(10)
                if (raw.isNaN() || raw.isInfinite() || raw < 0f) null else raw
            }.getOrNull()
        } else {
            null
        }

        val thermalLabel = if (!thermalAvailable) {
            "Unavailable"
        } else {
            when (thermalCode) {
                PowerManager.THERMAL_STATUS_NONE -> "None (Normal)"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> "Unavailable"
            }
        }

        val severity = ThermalGuardEvaluator.classifySeverity(
            batteryTempC = tempC,
            warningCelsius = warningCelsius,
            autoCoolCelsius = autoCoolCelsius,
            thermalStatusCode = thermalCode
        )

        val snap = ThermalSnapshot(
            tempCelsius = tempC,
            isCharging = isCharging,
            thermalStatusCode = thermalCode,
            thermalStatusAvailable = thermalAvailable,
            thermalStatusLabel = thermalLabel,
            thermalHeadroom = headroom,
            severity = severity,
            coolDownActive = screenVisionThermalPaused,
            lastActionSummary = lastCoolActionSummary,
            updatedAtMs = System.currentTimeMillis()
        )
        _snapshot.value = snap
        return snap
    }

    fun consumeTransitionEvent(snap: ThermalSnapshot, warningCelsius: Float): ThermalEventType {
        val event = ThermalGuardEvaluator.evaluateTransition(
            previousSeverity = lastEvaluatedSeverity,
            currentSeverity = snap.severity,
            batteryTempC = snap.tempCelsius,
            warningCelsius = warningCelsius
        )
        lastEvaluatedSeverity = snap.severity
        return event
    }

    fun buildContextualTips(snap: ThermalSnapshot): String {
        val tips = mutableListOf<String>()
        if (snap.isCharging) {
            tips += "Unplug the charger for 10 minutes to reduce charging heat"
        }
        if (snap.tempCelsius >= 40f || snap.severity != ThermalSeverity.NORMAL) {
            tips += "Remove the phone case, place it on a cool surface, and lower screen brightness"
            tips += "Pause heavy apps, camera recording, or 5G hotspot briefly"
        } else {
            val t = if (snap.tempCelsius > 0f) String.format(Locale.ENGLISH, "%.1f°C", snap.tempCelsius) else "normal"
            tips += "Battery temperature is normal ($t)"
        }
        return tips.joinToString("; ")
    }

    fun shouldFireVoiceAlert(nowMs: Long = System.currentTimeMillis()): Boolean =
        ThermalGuardEvaluator.shouldFireAlert(lastAlertSpokenAtMs, nowMs, ALERT_COOLDOWN_MS)

    fun markVoiceAlertSpoken(nowMs: Long = System.currentTimeMillis()) {
        lastAlertSpokenAtMs = nowMs
    }

    fun shouldFireNotification(nowMs: Long = System.currentTimeMillis()): Boolean =
        ThermalGuardEvaluator.shouldFireAlert(lastNotificationAtMs, nowMs, ALERT_COOLDOWN_MS)

    fun markNotificationSent(nowMs: Long = System.currentTimeMillis()) {
        lastNotificationAtMs = nowMs
    }

    fun postThermalNotification(
        context: Context,
        title: String,
        body: String,
        isCoolReport: Boolean = false
    ) {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_THERMAL_GUARD,
                "Thermal & Cooling Guard",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Battery temperature warnings, auto-cool reports, and recovery alerts."
            }
            nm.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(appCtx, CHANNEL_THERMAL_GUARD)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        nm.notify(if (isCoolReport) NOTIF_ID_COOL_REPORT else NOTIF_ID_WARNING, notification)
    }

    fun recordAction(summary: String) {
        val entry = ThermalActionLog(System.currentTimeMillis(), summary)
        lastCoolActionSummary = summary
        _actionHistory.value = (listOf(entry) + _actionHistory.value).take(MAX_HISTORY_ITEMS)
    }

    fun executeRealCoolDown(
        context: Context,
        pauseScreenVision: Boolean,
        stopIdleLinuxEngine: Boolean,
        isActiveBuildRunning: Boolean = false
    ): String {
        val appCtx = context.applicationContext
        val actions = mutableListOf<String>()
        if (pauseScreenVision) {
            screenVisionThermalPaused = true
            actions += "Paused Venom Live Screen Vision capture"
        }
        val running = com.venomai.free.terminal.VenomBridgeService.state.value.serviceRunning
        when (ThermalGuardEvaluator.decideLinuxStopAction(stopIdleLinuxEngine, running, isActiveBuildRunning)) {
            "stop" -> {
                com.venomai.free.terminal.VenomBridgeService.stop(appCtx)
                actions += "Stopped idle Venom Linux Engine"
            }
            "skipped_active_build" -> {
                actions += "Skipped stopping Linux Engine (active build in progress)"
            }
            "idle" -> {
                actions += "Venom Linux Engine already idle"
            }
        }
        val summary = if (actions.isNotEmpty()) {
            actions.joinToString(" • ")
        } else {
            "Check completed — no Venom background workloads needed throttling"
        }
        recordAction(summary)
        readSnapshot(appCtx)
        return summary
    }

    fun resumeFromCoolDown(context: Context) {
        screenVisionThermalPaused = false
        recordAction("Resumed normal Venom workload monitoring")
        readSnapshot(context)
    }
}
