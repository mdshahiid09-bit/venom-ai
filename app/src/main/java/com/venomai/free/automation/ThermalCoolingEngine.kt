package com.venomai.free.automation

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ThermalSnapshot(
    val tempCelsius: Float = 0f,
    val isCharging: Boolean = false,
    val thermalStatusCode: Int = 0,
    val thermalStatusLabel: String = "Normal",
    val coolDownActive: Boolean = false,
    val lastActionSummary: String = "Monitoring normally",
    val updatedAtMs: Long = 0L
)

/**
 * 100% real Android thermal & cooling guard using BatteryManager temperature + PowerManager thermal status.
 * Executes honest Venom-level cooling (pausing Screen Vision capture + stopping idle Built-In Linux Engine)
 * and enforces a 10-minute cooldown on spoken alerts.
 */
object ThermalCoolingEngine {

    private const val ALERT_COOLDOWN_MS = 10 * 60_000L

    @Volatile
    var screenVisionThermalPaused: Boolean = false

    @Volatile
    private var lastAlertSpokenAtMs: Long = 0L

    @Volatile
    private var lastCoolActionSummary: String = "Monitoring normally"

    private val _snapshot = MutableStateFlow(ThermalSnapshot())
    val snapshot: StateFlow<ThermalSnapshot> = _snapshot.asStateFlow()

    fun readSnapshot(context: Context): ThermalSnapshot {
        val appCtx = context.applicationContext
        val intent = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = if (rawTemp > 0) rawTemp / 10f else 0f
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val thermalCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            }.getOrDefault(0)
        } else 0

        val thermalLabel = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> when (thermalCode) {
                PowerManager.THERMAL_STATUS_NONE -> when {
                    tempC >= 41f -> "High Heat"
                    tempC >= 38f -> "Thoda Garam (Light Warmth)"
                    else -> "Normal"
                }
                PowerManager.THERMAL_STATUS_LIGHT -> "Thoda Garam (Light Warmth)"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Heat"
                PowerManager.THERMAL_STATUS_SEVERE -> "High Heat (Severe)"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical Heat"
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Emergency Heat"
                else -> if (tempC >= 38f) "Thoda Garam (Light Warmth)" else "Normal"
            }
            tempC >= 41f -> "High Heat"
            tempC >= 38f -> "Thoda Garam (Light Warmth)"
            else -> "Normal"
        }

        val snap = ThermalSnapshot(
            tempCelsius = tempC,
            isCharging = isCharging,
            thermalStatusCode = thermalCode,
            thermalStatusLabel = thermalLabel,
            coolDownActive = screenVisionThermalPaused,
            lastActionSummary = lastCoolActionSummary,
            updatedAtMs = System.currentTimeMillis()
        )
        _snapshot.value = snap
        return snap
    }

    fun buildContextualTips(snap: ThermalSnapshot): String {
        val tips = mutableListOf<String>()
        if (snap.isCharging) {
            tips += "Charger 10 minute ke liye nikal do (fast charging sabse zyada heat banati hai)"
        }
        if (snap.tempCelsius >= 41f) {
            tips += "Back cover hata kar phone ko thandi surface par rakho aur brightness thodi kam karo"
            tips += "Heavy 5G hotspot, camera ya background gaming kuch minute ke liye band karo"
        } else if (snap.tempCelsius >= 38f) {
            tips += "Screen brightness thodi kam karo aur heavy background apps band rakhne se phone jaldi thanda ho jayega"
        } else {
            tips += "Phone ka temperature bilkul normal hai (${String.format("%.1f", snap.tempCelsius)}°C)"
        }
        return tips.joinToString("; ")
    }

    fun shouldFireVoiceAlert(nowMs: Long = System.currentTimeMillis()): Boolean {
        return (nowMs - lastAlertSpokenAtMs) >= ALERT_COOLDOWN_MS
    }

    fun markVoiceAlertSpoken(nowMs: Long = System.currentTimeMillis()) {
        lastAlertSpokenAtMs = nowMs
    }

    fun executeRealCoolDown(
        context: Context,
        pauseScreenVision: Boolean,
        stopIdleLinuxEngine: Boolean
    ): String {
        val appCtx = context.applicationContext
        val actions = mutableListOf<String>()
        if (pauseScreenVision) {
            screenVisionThermalPaused = true
            actions += "Paused Live Screen Vision capture"
        }
        if (stopIdleLinuxEngine) {
            val running = com.venomai.free.terminal.VenomBridgeService.state.value.serviceRunning
            if (running) {
                com.venomai.free.terminal.VenomBridgeService.stop(appCtx)
                actions += "Stopped Built-In Linux Coding Engine"
            }
        }
        val summary = if (actions.isNotEmpty()) {
            actions.joinToString(" + ")
        } else {
            "Thermal check completed (all heavy Venom engines already idle)"
        }
        lastCoolActionSummary = summary
        readSnapshot(appCtx)
        return summary
    }

    fun resumeFromCoolDown(context: Context) {
        screenVisionThermalPaused = false
        lastCoolActionSummary = "Resumed normal monitoring"
        readSnapshot(context)
    }
}
