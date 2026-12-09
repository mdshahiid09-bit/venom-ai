package com.venomai.free.data.tools

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Phase 4: Dedicated Hardware Tools (Flashlight with SOS blink, Per-Stream Volume Control,
 * DND Mode, and Smart Hinglish/English App Launcher) routed via hardware_control_gateway
 * without duplicating any existing 21+ tool names.
 */
class Phase4HardwareTools(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var sosJob: Job? = null

    fun execute(args: JsonObject): ToolExecutionResult {
        val tool = args["tool"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        return when (tool) {
            "flashlight" -> executeFlashlight(action)
            "volume" -> executeVolumeControl(args, action)
            "dnd" -> executeDndMode(action)
            "app_launcher" -> executeSmartAppLauncher(args["app_name"]?.jsonPrimitive?.contentOrNull.orEmpty())
            else -> ToolExecutionResult(
                responseText = "Unsupported hardware tool '$tool'. Supported: flashlight, volume, dnd, app_launcher.",
                chatNotice = "Unknown hardware tool",
                isError = true
            )
        }
    }

    private fun findRearTorchCameraId(cm: CameraManager): String? {
        return cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
            hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }

    fun executeFlashlight(action: String): ToolExecutionResult = runCatching {
        val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camId = findRearTorchCameraId(cm)
            ?: return ToolExecutionResult("No flashlight hardware found on this device.", "No torch hardware", isError = true)

        when (action) {
            "sos", "blink" -> {
                sosJob?.cancel()
                sosJob = scope.launch {
                    val patternMs = longArrayOf(
                        200, 200, 200, 200, 200, 450, // S (...)
                        600, 200, 600, 200, 600, 450, // O (---)
                        200, 200, 200, 200, 200, 1200 // S (...)
                    )
                    while (isActive) {
                        var on = true
                        for (ms in patternMs) {
                            if (!isActive) break
                            runCatching { cm.setTorchMode(camId, on) }
                            delay(ms)
                            on = !on
                        }
                    }
                    runCatching { cm.setTorchMode(camId, false) }
                }
                ToolExecutionResult("Flashlight SOS blink started. Say 'torch off' to stop.", "Torch SOS ON")
            }
            "off", "stop" -> {
                sosJob?.cancel()
                sosJob = null
                cm.setTorchMode(camId, false)
                ToolExecutionResult("Flashlight turned OFF.", "Torch OFF")
            }
            else -> {
                sosJob?.cancel()
                sosJob = null
                cm.setTorchMode(camId, true)
                ToolExecutionResult("Flashlight turned ON.", "Torch ON")
            }
        }
    }.getOrElse { e ->
        ToolExecutionResult("Flashlight error: ${e.localizedMessage ?: "unavailable"}", "Torch error", isError = true)
    }

    fun executeVolumeControl(args: JsonObject, action: String): ToolExecutionResult = runCatching {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streamName = args["stream"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val streamType = when {
            streamName.contains("ring") -> AudioManager.STREAM_RING
            streamName.contains("alarm") -> AudioManager.STREAM_ALARM
            streamName.contains("call") || streamName.contains("voice") -> AudioManager.STREAM_VOICE_CALL
            streamName.contains("notif") -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val label = when (streamType) {
            AudioManager.STREAM_RING -> "Ring"
            AudioManager.STREAM_ALARM -> "Alarm"
            AudioManager.STREAM_VOICE_CALL -> "Call"
            AudioManager.STREAM_NOTIFICATION -> "Notification"
            else -> "Media"
        }
        val maxVol = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val curVol = am.getStreamVolume(streamType)
        val curPct = (curVol * 100) / maxVol

        if (action == "status" || action == "get") {
            return ToolExecutionResult("$label volume is currently at $curPct% ($curVol/$maxVol).", "$label vol: $curPct%")
        }

        val percent = args["percent"]?.jsonPrimitive?.intOrNull
        val targetVol = when {
            percent != null -> ((percent.coerceIn(0, 100) / 100f) * maxVol).toInt().coerceIn(0, maxVol)
            action == "up" || action == "increase" -> (curVol + (maxVol / 5).coerceAtLeast(1)).coerceAtMost(maxVol)
            action == "down" || action == "decrease" -> (curVol - (maxVol / 5).coerceAtLeast(1)).coerceAtLeast(0)
            action == "mute" -> 0
            action == "max" -> maxVol
            else -> curVol
        }

        am.setStreamVolume(streamType, targetVol, AudioManager.FLAG_SHOW_UI)
        val verifiedPct = (am.getStreamVolume(streamType) * 100) / maxVol
        ToolExecutionResult("$label volume set to $verifiedPct%.", "$label vol -> $verifiedPct%")
    }.getOrElse { e ->
        ToolExecutionResult("Volume control error: ${e.localizedMessage ?: "denied"}", "Volume error", isError = true)
    }

    fun executeDndMode(action: String): ToolExecutionResult = runCatching {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!VenomAccessibilityService.launchActivityFromBackground(intent)) {
                appContext.startActivity(intent)
            }
            return ToolExecutionResult(
                "Do Not Disturb access is required. Opened DND Access settings — grant Venom Ai access and retry.",
                "Grant DND Access",
                isError = true
            )
        }
        val (filter, label) = when (action) {
            "off", "disable", "all" -> NotificationManager.INTERRUPTION_FILTER_ALL to "OFF"
            "alarms", "alarms_only" -> NotificationManager.INTERRUPTION_FILTER_ALARMS to "Alarms Only"
            "total_silence", "silent", "none" -> NotificationManager.INTERRUPTION_FILTER_NONE to "Total Silence"
            else -> NotificationManager.INTERRUPTION_FILTER_PRIORITY to "Priority Only"
        }
        nm.setInterruptionFilter(filter)
        ToolExecutionResult("Do Not Disturb set to $label.", "DND -> $label")
    }.getOrElse { e ->
        ToolExecutionResult("DND error: ${e.localizedMessage ?: "failed"}", "DND error", isError = true)
    }

    fun executeSmartAppLauncher(rawName: String): ToolExecutionResult = runCatching {
        val cleaned = rawName.trim().lowercase()
        if (cleaned.isEmpty()) {
            return ToolExecutionResult("Please specify which app to open.", "App name missing", isError = true)
        }
        val aliasMap = mapOf(
            "yt" to "youtube",
            "wa" to "whatsapp",
            "insta" to "instagram",
            "ig" to "instagram",
            "fb" to "facebook",
            "gpay" to "google pay",
            "paytm" to "paytm",
            "phonepe" to "phonepe",
            "maps" to "maps",
            "chrome" to "chrome",
            "calc" to "calculator",
            "cam" to "camera"
        )
        val query = aliasMap[cleaned] ?: cleaned
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val matched = apps.firstOrNull { it.loadLabel(pm).toString().equals(query, ignoreCase = true) }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().contains(query, ignoreCase = true) }
            ?: apps.firstOrNull { it.activityInfo.packageName.contains(query.replace(" ", ""), ignoreCase = true) }

        if (matched == null) {
            return ToolExecutionResult("App '$rawName' not found on this phone.", "App not found", isError = true)
        }
        val launchIntent = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return ToolExecutionResult("Cannot launch ${matched.loadLabel(pm)}.", "Launch failed", isError = true)

        val launched = VenomAccessibilityService.launchActivityFromBackground(launchIntent) || runCatching {
            appContext.startActivity(launchIntent)
            true
        }.getOrDefault(false)

        val appLabel = matched.loadLabel(pm).toString()
        if (launched) {
            ToolExecutionResult("Opened $appLabel.", "Opened $appLabel")
        } else {
            ToolExecutionResult("Could not open $appLabel from background.", "Open failed", isError = true)
        }
    }.getOrElse { e ->
        ToolExecutionResult("App launcher error: ${e.localizedMessage ?: "failed"}", "Launcher error", isError = true)
    }
}
