package com.venomai.free.automation

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class VerifiedOutcomeType {
    VERIFIED_SUCCESS,
    FAILED,
    NEEDS_PERMISSION,
    RESTRICTED_BY_OS
}

data class VerifiedToolOutcome(
    val toolName: String,
    val type: VerifiedOutcomeType,
    val summary: String,
    val detail: String = ""
)

/**
 * Pure-JVM bounded retry & error classification module (zero infinite loops, zero extra LLM calls).
 */
object TaskErrorRecoveryModule {
    const val MAX_RETRIES = 2

    fun shouldRetry(attemptIndex: Int, outcomeType: VerifiedOutcomeType): Boolean {
        if (attemptIndex >= MAX_RETRIES) return false
        return outcomeType == VerifiedOutcomeType.FAILED
    }

    fun backoffMs(attemptIndex: Int): Long {
        return when (attemptIndex.coerceAtLeast(0)) {
            0 -> 450L
            1 -> 900L
            else -> 1_500L
        }
    }

    fun classifyError(errorMessage: String?): VerifiedOutcomeType {
        val msg = errorMessage.orEmpty().lowercase()
        return when {
            msg.contains("permission") || msg.contains("securityexception") || msg.contains("not granted") ->
                VerifiedOutcomeType.NEEDS_PERMISSION
            msg.contains("android 10") || msg.contains("restricted") || msg.contains("not allowed") ->
                VerifiedOutcomeType.RESTRICTED_BY_OS
            else -> VerifiedOutcomeType.FAILED
        }
    }
}

/**
 * Fast local security & OS-restriction check before attempting silent background mutations.
 */
object TaskSecurityGuard {
    private val osRestrictedSilentToggles = setOf("toggle_airplane_mode", "toggle_mobile_data", "toggle_gps")

    fun isSilentToggleBlockedByOs(toolName: String, sdkInt: Int): Boolean {
        if (sdkInt < Build.VERSION_CODES.Q) return false
        return toolName.trim().lowercase() in osRestrictedSilentToggles
    }
}

/**
 * Real-time read-only hardware truth snapshot (zero camera permission, zero battery drain).
 */
data class DeviceHardwareTruthSnapshot(
    val isTorchOn: Boolean?,
    val batteryPercent: Int?,
    val isCharging: Boolean?,
    val mediaVolumePercent: Int?,
    val ringerMode: String,
    val isDndOn: Boolean?,
    val isWifiOn: Boolean?,
    val isBluetoothOn: Boolean?,
    val isScreenOn: Boolean?,
    val isMusicActive: Boolean?
) {
    fun toContextLine(): String {
        val parts = mutableListOf<String>()
        isTorchOn?.let { parts.add("torch=${if (it) "ON" else "OFF"}") }
        batteryPercent?.let {
            val ch = if (isCharging == true) "+charging" else ""
            parts.add("battery=${it}%$ch")
        }
        mediaVolumePercent?.let { parts.add("volume=${it}%") }
        parts.add("ringer=$ringerMode")
        isDndOn?.let { parts.add("dnd=${if (it) "ON" else "OFF"}") }
        isWifiOn?.let { parts.add("wifi=${if (it) "ON" else "OFF"}") }
        isBluetoothOn?.let { parts.add("bt=${if (it) "ON" else "OFF"}") }
        isScreenOn?.let { parts.add("screen=${if (it) "ON" else "OFF"}") }
        isMusicActive?.let { parts.add("music=${if (it) "PLAYING" else "IDLE"}") }
        return parts.joinToString(", ")
    }
}

object DeviceHardwareTruthMonitor {
    private val torchStateRef = AtomicReference<Boolean?>(null)
    private val registered = AtomicBoolean(false)

    fun ensureRegistered(context: Context) {
        if (!registered.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        runCatching {
            val cm = appCtx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val flashIds = cm.cameraIdList.filter { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }.toSet()
            if (flashIds.isEmpty()) return
            cm.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId in flashIds) torchStateRef.set(enabled)
                    }

                    override fun onTorchModeUnavailable(cameraId: String) {
                        if (cameraId in flashIds) torchStateRef.set(null)
                    }
                },
                Handler(Looper.getMainLooper())
            )
        }.onFailure { registered.set(false) }
    }

    fun getCurrentTorchState(context: Context): Boolean? {
        ensureRegistered(context)
        return torchStateRef.get()
    }

    fun captureSnapshot(context: Context): DeviceHardwareTruthSnapshot {
        val appCtx = context.applicationContext
        ensureRegistered(appCtx)

        val batteryIntent = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else null
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = if (status >= 0) {
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        } else null

        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val volPct = am?.let {
            val cur = it.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            ((cur * 100f) / max).toInt()
        }
        val ringer = when (am?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            AudioManager.RINGER_MODE_NORMAL -> "NORMAL"
            else -> "UNKNOWN"
        }

        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndOn = runCatching {
            nm?.currentInterruptionFilter?.let { it != NotificationManager.INTERRUPTION_FILTER_ALL }
        }.getOrNull()

        val wifiOn = runCatching {
            @Suppress("DEPRECATION")
            (appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.isWifiEnabled
        }.getOrNull()

        val btOn = runCatching {
            (appCtx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled
        }.getOrNull()

        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val screenOn = runCatching { pm?.isInteractive }.getOrNull()

        return DeviceHardwareTruthSnapshot(
            isTorchOn = torchStateRef.get(),
            batteryPercent = batteryPct,
            isCharging = charging,
            mediaVolumePercent = volPct,
            ringerMode = ringer,
            isDndOn = dndOn,
            isWifiOn = wifiOn,
            isBluetoothOn = btOn,
            isScreenOn = screenOn,
            isMusicActive = runCatching { am?.isMusicActive }.getOrNull()
        )
    }
}
