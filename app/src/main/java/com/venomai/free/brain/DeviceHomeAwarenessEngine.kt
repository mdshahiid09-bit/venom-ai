package com.venomai.free.brain

import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.data.tools.VenomNotificationListenerService
import java.util.Locale

data class DeviceHomeSnapshot(
    val deviceModel: String,
    val androidVersion: String,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val chargeSource: String,
    val batteryTempC: Float,
    val powerSaveMode: Boolean,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val storageFreeGb: Float,
    val storageTotalGb: Float,
    val networkStatus: String,
    val bluetoothOn: Boolean?,
    val brightnessPercent: Int,
    val mediaVolumePercent: Int,
    val ringVolumePercent: Int,
    val dndStatus: String,
    val isMusicPlaying: Boolean,
    val screenInteractive: Boolean,
    val accessibilityRunning: Boolean,
    val activeAppBrief: String,
    val installedUserAppsCount: Int,
    val topInstalledApps: List<String>,
    val recentNotifications: List<String>,
    val latestNotificationKey: String?,
    val latestNotificationSummary: String?
)

data class ProactiveHomeState(
    var lowBatteryAlerted: Boolean = false,
    var fullBatteryReminderCount: Int = 0,
    var lastFullBatteryAlertAtMs: Long = 0L,
    var lastHeatAlertAtMs: Long = 0L,
    var lastAlertedNotifKey: String? = null
)

data class ProactiveHomeAlert(
    val type: String,
    val promptDirective: String
)

/**
 * Gives Venom AI complete A-to-Z live awareness of the user's Android device ("Phone = Venom's Home")
 * plus proactive home-owner alerts (low battery, overheating, important new notifications).
 */
object DeviceHomeAwarenessEngine {

    @Volatile
    private var torchCallbackRegistered: Boolean = false
    @Volatile
    private var liveTorchOn: Boolean? = null
    @Volatile
    private var cachedInstalledApps: Pair<Int, List<String>>? = null

    fun ensureTorchTrackerRegistered(context: Context) {
        if (torchCallbackRegistered) return
        val appCtx = context.applicationContext
        runCatching {
            val cm = appCtx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            cm.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        liveTorchOn = enabled
                    }
                    override fun onTorchModeUnavailable(cameraId: String) {
                        liveTorchOn = false
                    }
                },
                Handler(Looper.getMainLooper())
            )
            torchCallbackRegistered = true
        }
    }

    fun isTorchCurrentlyOn(): Boolean? = liveTorchOn
    @Volatile
    private var cachedInstalledAppsAtMs: Long = 0L
    private const val INSTALLED_APPS_CACHE_MS = 5 * 60_000L

    fun captureHomeSnapshot(context: Context): DeviceHomeSnapshot {
        val appCtx = context.applicationContext
        val deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim()
        val androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

        // Battery & Temperature
        val batteryIntent = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
        val batteryPct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargeSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (isCharging) "Charging" else "Battery"
        }
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val batteryTempC = tempTenths / 10f

        // Power & Screen state
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val screenOn = runCatching { pm?.isInteractive == true }.getOrDefault(true)

        // RAM
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val ramTotalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val ramAvailMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
        val ramUsedMb = (ramTotalMb - ramAvailMb).coerceAtLeast(0L)

        // Storage
        val (freeGb, totalGb) = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes.toFloat() / (1024f * 1024f * 1024f)
            val free = stat.availableBytes.toFloat() / (1024f * 1024f * 1024f)
            free to total
        }.getOrDefault(0f to 0f)

        // Network
        val networkStatus = runCatching {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data (4G/5G)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Online"
            }
        }.getOrDefault("Unknown")

        // Bluetooth (guarded against Android 12+ SecurityException)
        val bluetoothOn: Boolean? = runCatching {
            val bm = appCtx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter?.isEnabled
        }.getOrNull()

        // Brightness
        val brightnessPct = runCatching {
            val raw = Settings.System.getInt(appCtx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            ((raw * 100) / 255).coerceIn(0, 100)
        }.getOrDefault(-1)

        // Audio / Volumes / Music
        val audio = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mediaVolPct = runCatching {
            val cur = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
            val max = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
            ((cur * 100) / max).coerceIn(0, 100)
        }.getOrDefault(-1)
        val ringVolPct = runCatching {
            val cur = audio?.getStreamVolume(AudioManager.STREAM_RING) ?: 0
            val max = (audio?.getStreamMaxVolume(AudioManager.STREAM_RING) ?: 7).coerceAtLeast(1)
            ((cur * 100) / max).coerceIn(0, 100)
        }.getOrDefault(-1)
        val isMusicPlaying = runCatching { audio?.isMusicActive == true }.getOrDefault(false)

        // DND
        val dndStatus = runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            when (nm?.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_NONE -> "Total Silence"
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "Priority DND"
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Alarms Only"
                else -> "Off"
            }
        }.getOrDefault("Off")

        // Active App & Screen Vision
        val accessibilityRunning = VenomAccessibilityService.isRunning()
        val activeAppBrief = if (accessibilityRunning) {
            VenomAccessibilityService.captureActiveAppBrief(appCtx)
        } else {
            "Accessibility OFF (cannot see live foreground app)"
        }

        // Installed User Apps (cached 5 min)
        val (userAppsCount, topApps) = getCachedInstalledUserApps(appCtx)

        // Recent Notifications
        val recentNotifItems = runCatching {
            VenomNotificationListenerService.getRecentNotifications()
        }.getOrDefault(emptyList())
        val recentNotifLines = recentNotifItems.take(3).map { item ->
            val preview = if (item.isSensitiveRedacted) "[Private]" else item.text.take(55)
            "${item.appName}: ${item.title.take(30)} — $preview"
        }
        val newest = recentNotifItems.firstOrNull()
        val newestSummary = newest?.let {
            if (it.isSensitiveRedacted) "${it.appName} se ek private notification aaya hai"
            else "${it.appName} par ${it.title.take(30)}: ${it.text.take(60)}"
        }

        return DeviceHomeSnapshot(
            deviceModel = deviceModel,
            androidVersion = androidVersion,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            chargeSource = chargeSource,
            batteryTempC = batteryTempC,
            powerSaveMode = powerSave,
            ramUsedMb = ramUsedMb,
            ramTotalMb = ramTotalMb,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            networkStatus = networkStatus,
            bluetoothOn = bluetoothOn,
            brightnessPercent = brightnessPct,
            mediaVolumePercent = mediaVolPct,
            ringVolumePercent = ringVolPct,
            dndStatus = dndStatus,
            isMusicPlaying = isMusicPlaying,
            screenInteractive = screenOn,
            accessibilityRunning = accessibilityRunning,
            activeAppBrief = activeAppBrief,
            installedUserAppsCount = userAppsCount,
            topInstalledApps = topApps,
            recentNotifications = recentNotifLines,
            latestNotificationKey = newest?.key,
            latestNotificationSummary = newestSummary
        )
    }

    fun buildHomePromptBlock(context: Context): String {
        val snap = runCatching { captureHomeSnapshot(context) }.getOrNull() ?: return ""
        val tempStr = String.format(Locale.US, "%.1f°C", snap.batteryTempC)
        val freeGbStr = String.format(Locale.US, "%.1f", snap.storageFreeGb)
        val totalGbStr = String.format(Locale.US, "%.1f", snap.storageTotalGb)
        val btStr = when (snap.bluetoothOn) {
            true -> "ON"
            false -> "OFF"
            null -> "Unknown"
        }
        val sb = StringBuilder()
        sb.append("[PHONE HOME — LIVE A-TO-Z SYSTEM AWARENESS]\n")
        sb.append("This Android phone is YOUR OWN HOME. You live inside it and know its full live state A-to-Z:\n")
        sb.append("- Device: ${snap.deviceModel} | ${snap.androidVersion}\n")
        sb.append("- Battery: ${snap.batteryPercent}% (${snap.chargeSource}, Temp: $tempStr, PowerSaver: ${if (snap.powerSaveMode) "ON" else "OFF"})\n")
        sb.append("- Memory & Storage: RAM ${snap.ramUsedMb}/${snap.ramTotalMb} MB used | Storage ${freeGbStr}/${totalGbStr} GB free\n")
        val torchLabel = when (liveTorchOn) { true -> "ON"; false -> "OFF"; null -> "Unknown" }
        sb.append("- Connectivity & Controls: Torch/Flashlight=$torchLabel, Network=${snap.networkStatus}, Bluetooth=$btStr, Brightness=${snap.brightnessPercent}%, MediaVol=${snap.mediaVolumePercent}%, RingVol=${snap.ringVolumePercent}%, DND=${snap.dndStatus}, MusicPlaying=${if (snap.isMusicPlaying) "YES" else "NO"}\n")
        sb.append("- Live Screen Eyes: ${if (snap.accessibilityRunning) "ACTIVE (continuous live screen frames streaming)" else "INACTIVE (ask user to enable Venom AI Accessibility Service)"} | Foreground: ${snap.activeAppBrief}\n")
        if (snap.installedUserAppsCount > 0) {
            sb.append("- Installed User Apps (${snap.installedUserAppsCount}): ${snap.topInstalledApps.joinToString(", ")}\n")
        }
        if (snap.recentNotifications.isNotEmpty()) {
            sb.append("- Recent Notifications: ${snap.recentNotifications.joinToString(" | ")}\n")
        }
        sb.append("Use these real live facts naturally whenever the user asks about their phone, screen, apps, battery, storage, RAM, or notifications, and call read_screen_tool anytime you want a crisp fresh UI/OCR scan.")
        return sb.toString().trim()
    }

    fun captureCompactStatusLine(context: Context): String {
        val snap = runCatching { captureHomeSnapshot(context) }.getOrNull() ?: return ""
        val tempStr = String.format(Locale.US, "%.1f°C", snap.batteryTempC)
        val freeGbStr = String.format(Locale.US, "%.1fGB", snap.storageFreeGb)
        val torchStr = when (liveTorchOn) { true -> "ON"; false -> "OFF"; null -> "?" }
        return "[Phone Home Live: Torch=$torchStr | App=${snap.activeAppBrief} | Battery ${snap.batteryPercent}% (${snap.chargeSource}, $tempStr) | RAM ${snap.ramUsedMb}/${snap.ramTotalMb}MB | Free $freeGbStr | ${snap.networkStatus}]"
    }

    fun evaluateProactiveAlert(
        snapshot: DeviceHomeSnapshot,
        state: ProactiveHomeState,
        nowMs: Long = System.currentTimeMillis(),
        girlfriendModeActive: Boolean = false
    ): ProactiveHomeAlert? {
        // 1. Low battery proactive alert (<= 15% and not charging)
        if (snapshot.batteryPercent in 1..15 && !snapshot.isCharging) {
            if (!state.lowBatteryAlerted) {
                state.lowBatteryAlerted = true
                return ProactiveHomeAlert(
                    type = "LOW_BATTERY",
                    promptDirective = "[PROACTIVE HOME ALERT — LOW BATTERY]: Phone battery just dropped to ${snapshot.batteryPercent}% (not charging). Naturally and briefly warn the user right now in your active persona/voice to plug in the charger."
                )
            }
        } else if (snapshot.batteryPercent >= 20 || snapshot.isCharging) {
            state.lowBatteryAlerted = false
        }

        // 1B. Full battery 100% unplug guard (up to 3 escalating reminders while still plugged in)
        if (snapshot.batteryPercent >= 100 && snapshot.isCharging) {
            val cooldownMs = 2 * 60_000L
            val canTrigger = state.fullBatteryReminderCount == 0 ||
                (state.fullBatteryReminderCount < 3 && (nowMs - state.lastFullBatteryAlertAtMs) >= cooldownMs)
            if (canTrigger) {
                state.fullBatteryReminderCount += 1
                state.lastFullBatteryAlertAtMs = nowMs
                val attempt = state.fullBatteryReminderCount
                val toneDirective = if (girlfriendModeActive) {
                    when (attempt) {
                        1 -> "Speak right now in your warm, natural, slightly bossy Hinglish Girlfriend voice. Tell him clearly that his phone battery is 100% full charged and firmly tell him to unplug the charger right now (1-2 short spoken lines)."
                        2 -> "Speak right now in an insistent, caring-scolding Hinglish Girlfriend voice (nakhre + care). Remind him again that the battery is STILL 100% full and plugged in — tell him to unplug the charger immediately so the battery doesn't get damaged (1-2 short spoken lines)."
                        else -> "Speak right now in a strict, firm, loving-angry Hinglish Girlfriend voice (final warning). Say you already told him twice, the battery is still 100% on charge — force him to unplug the charger RIGHT NOW (1-2 short spoken lines)."
                    }
                } else {
                    when (attempt) {
                        1 -> "Speak right now in a firm, caring Hinglish voice. Announce that battery is 100% full charged and tell the user to unplug the charger now (1-2 short spoken lines)."
                        2 -> "Speak right now in a firmer Hinglish voice. Remind the user the battery is still 100% and plugged in — ask them to unplug the charger immediately (1-2 short spoken lines)."
                        else -> "Speak right now in a strict urgent Hinglish voice (final reminder). Tell the user to unplug the charger right now to protect battery health (1-2 short spoken lines)."
                    }
                }
                return ProactiveHomeAlert(
                    type = "FULL_BATTERY",
                    promptDirective = "[PROACTIVE HOME ALERT — FULL BATTERY 100% (Reminder $attempt/3)]: Phone battery is ${snapshot.batteryPercent}% and still plugged into ${snapshot.chargeSource}. $toneDirective"
                )
            }
        } else if (!snapshot.isCharging || snapshot.batteryPercent < 98) {
            state.fullBatteryReminderCount = 0
            state.lastFullBatteryAlertAtMs = 0L
        }

        // 2. High temperature proactive alert (>= 42.0°C, 15-min cooldown)
        if (snapshot.batteryTempC >= 42.0f && (nowMs - state.lastHeatAlertAtMs) >= 15 * 60_000L) {
            state.lastHeatAlertAtMs = nowMs
            val tempStr = String.format(Locale.US, "%.1f°C", snapshot.batteryTempC)
            return ProactiveHomeAlert(
                type = "HIGH_TEMP",
                promptDirective = "[PROACTIVE HOME ALERT — OVERHEATING]: Phone battery temperature reached $tempStr. Briefly and naturally warn the user in your active voice to let the phone cool down for a few minutes."
            )
        }

        // 3. New important notification proactive alert
        val key = snapshot.latestNotificationKey
        val summary = snapshot.latestNotificationSummary
        if (!key.isNullOrBlank() && !summary.isNullOrBlank() && key != state.lastAlertedNotifKey) {
            val isFirstSeed = state.lastAlertedNotifKey == null
            state.lastAlertedNotifKey = key
            if (!isFirstSeed) {
                return ProactiveHomeAlert(
                    type = "NEW_NOTIFICATION",
                    promptDirective = "[PROACTIVE HOME ALERT — NEW NOTIFICATION]: A new notification just arrived on the phone: $summary. Briefly and naturally mention it to the user in your active voice."
                )
            }
        }

        return null
    }

    private fun getCachedInstalledUserApps(context: Context): Pair<Int, List<String>> {
        val now = System.currentTimeMillis()
        val existing = cachedInstalledApps
        if (existing != null && (now - cachedInstalledAppsAtMs) < INSTALLED_APPS_CACHE_MS) {
            return existing
        }
        val result = runCatching {
            val pm = context.packageManager
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != context.packageName }
            val labels = apps.mapNotNull { info ->
                runCatching { pm.getApplicationLabel(info).toString().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
            }.distinct().sorted().take(18)
            apps.size to labels
        }.getOrDefault(0 to emptyList())
        cachedInstalledApps = result
        cachedInstalledAppsAtMs = now
        return result
    }
}
