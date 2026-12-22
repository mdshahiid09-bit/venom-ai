package com.venomai.free.data.tools

import android.app.NotificationManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import com.venomai.free.data.model.SearchSourceLink
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

class Phase1UtilityToolsExecutor(
    private val context: Context,
    private val isAppDarkMode: () -> Boolean,
    private val onSetAppDarkMode: (Boolean) -> Unit,
    private val isReadingModeEnabled: () -> Boolean,
    private val onSetReadingMode: (Boolean) -> Unit,
    private val isUltraBatterySaverEnabled: () -> Boolean,
    private val onSetUltraBatterySaver: (enabled: Boolean, thresholdPercent: Int?) -> Int,
    private val loadSavedMediaVolume: () -> Int,
    private val saveMediaVolume: (Int) -> Unit,
    private val onRecordWebSearch: (query: String, sources: List<SearchSourceLink>) -> Unit
) {
    private val appContext = context.applicationContext

    fun supports(name: String): Boolean = name in SUPPORTED_TOOL_NAMES

    fun execute(name: String, args: JsonObject): ToolExecutionResult {
        return when (name) {
            "screenshot_capture_tool" -> executeScreenshot()
            "battery_saver_mode_tool" -> executeBatterySaver(args)
            "dark_mode_tool" -> executeDarkMode(args)
            "mute_on_off_tool" -> executeMuteOnOff(args)
            "lock_screen_tool" -> executeLockScreen(args)
            "reading_mode_tool" -> executeReadingMode(args)
            "vibrate_mode_tool" -> executeVibrateMode(args)
            "ultra_battery_saver_mode_tool" -> executeUltraBatterySaver(args)
            "lock_orientation_mode_tool" -> executeLockOrientation(args)
            "web_search_tool" -> executeWebSearch(args)
            else -> ToolExecutionResult("Unsupported Phase 1 utility tool: $name", "unsupported tool", isError = true)
        }
    }

    private fun executeScreenshot(): ToolExecutionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return ToolExecutionResult(
                "Screenshot capture via Accessibility requires Android 9 (API 28) or higher.",
                "requires Android 9+",
                isError = true
            )
        }
        val ok = VenomAccessibilityService.takeScreenshot()
        if (ok) {
            return ToolExecutionResult("Screenshot captured successfully.", "screenshot captured")
        }
        openSafeSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        return ToolExecutionResult(
            "Accessibility Service is required to take a screenshot. I opened Accessibility Settings — please enable Venom Ai Accessibility Service and try again.",
            "accessibility required",
            isError = true
        )
    }

    private fun executeBatterySaver(args: JsonObject): ToolExecutionResult {
        val requested = args["enabled"]?.jsonPrimitive?.booleanOrNull
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val currentActive = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val opened = openSafeSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS) ||
            openSafeSettings(Intent.ACTION_POWER_USAGE_SUMMARY)
        val statusText = if (currentActive) "ON" else "OFF"
        return if (opened) {
            val actionHint = when (requested) {
                true -> "Android restricts apps from toggling system Battery Saver directly. System Battery Saver is currently $statusText; I opened Battery Saver Settings so you can turn it ON."
                false -> "Android restricts apps from toggling system Battery Saver directly. System Battery Saver is currently $statusText; I opened Battery Saver Settings so you can turn it OFF."
                null -> "System Battery Saver is currently $statusText. I opened Battery Saver Settings."
            }
            ToolExecutionResult(actionHint, "battery saver: $statusText")
        } else {
            ToolExecutionResult(
                "System Battery Saver is currently $statusText, and could not open Battery Saver Settings on this device.",
                "settings unavailable",
                isError = true
            )
        }
    }

    private fun executeDarkMode(args: JsonObject): ToolExecutionResult {
        val rawState = args["enabled"]?.jsonPrimitive?.booleanOrNull
            ?: args["on"]?.jsonPrimitive?.booleanOrNull
        val rawText = args["mode"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val scope = args["scope"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val beforeSystemDark = (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val nextDark = rawState ?: when {
            rawText.contains("light") || rawText.contains("off") || rawText.contains("band") -> false
            rawText.contains("dark") || rawText.contains("dake") || rawText.contains("on") || rawText.contains("chalu") -> true
            else -> !beforeSystemDark
        }

        // Explicit app-only toggle request
        if (scope == "app" || scope == "venom") {
            onSetAppDarkMode(nextDark)
            val label = if (nextDark) "Dark Mode ON" else "Light Mode ON"
            return ToolExecutionResult(
                "Venom AI in-app theme set to $label (Android system theme unchanged).",
                "app ${label.lowercase()}"
            )
        }

        val hasWriteSecure = appContext.checkSelfPermission(
            android.Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        var afterSystemDark = beforeSystemDark
        if (hasWriteSecure && beforeSystemDark != nextDark) {
            runCatching {
                Settings.Secure.putInt(
                    appContext.contentResolver,
                    "ui_night_mode",
                    if (nextDark) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO
                )
            }
            afterSystemDark = (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }

        val outcome = evaluateDarkModeOutcome(
            requestedDark = nextDark,
            beforeSystemDark = beforeSystemDark,
            afterSystemDark = afterSystemDark,
            hasWriteSecureSettings = hasWriteSecure
        )
        if (outcome.shouldOpenDisplaySettings) {
            openSafeSettings(Settings.ACTION_DISPLAY_SETTINGS)
        }
        return ToolExecutionResult(
            responseText = outcome.message,
            chatNotice = outcome.chatNotice,
            isError = outcome.isError
        )
    }

    private fun executeMuteOnOff(args: JsonObject): ToolExecutionResult {
        val mute = args["mute"]?.jsonPrimitive?.booleanOrNull
            ?: args["enabled"]?.jsonPrimitive?.booleanOrNull
            ?: true
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndGranted = runCatching { nm?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)
        if (!dndGranted) {
            openSafeSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            return ToolExecutionResult(
                "Do Not Disturb Policy Access permission is required to mute/unmute the phone ringer. I opened DND Policy Access Settings.",
                "DND access required",
                isError = true
            )
        }
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult("AudioManager unavailable.", "audio unavailable", isError = true)

        return runCatching {
            if (mute) {
                val curMedia = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (curMedia > 0) saveMediaVolume(curMedia)
                am.ringerMode = AudioManager.RINGER_MODE_SILENT
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                ToolExecutionResult("Phone muted (ringer silent and media volume muted).", "phone muted")
            } else {
                am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                val saved = loadSavedMediaVolume()
                if (saved > 0) {
                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, saved.coerceIn(1, maxVol), 0)
                }
                ToolExecutionResult("Phone unmuted (normal ringer and media volume restored).", "phone unmuted")
            }
        }.getOrElse { err ->
            ToolExecutionResult("Failed to change mute state: ${err.localizedMessage ?: "unknown error"}", "mute failed", isError = true)
        }
    }

    private fun executeLockScreen(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        if (action == "unlock" || action == "open") {
            openSafeSettings(Settings.ACTION_SECURITY_SETTINGS)
            return ToolExecutionResult(
                "For Android OS security, voice commands cannot bypass your PIN, pattern, or biometric lock screen. I opened Security Settings where you can configure Smart Lock / Extend Unlock.",
                "security settings opened"
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return ToolExecutionResult(
                "Locking the screen via Accessibility requires Android 9 (API 28) or higher.",
                "requires Android 9+",
                isError = true
            )
        }
        val ok = VenomAccessibilityService.lockScreen()
        if (ok) {
            return ToolExecutionResult("Screen locked.", "screen locked")
        }
        openSafeSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        return ToolExecutionResult(
            "Accessibility Service is required to lock the screen. I opened Accessibility Settings — please enable Venom Ai Accessibility Service.",
            "accessibility required",
            isError = true
        )
    }

    private fun executeReadingMode(args: JsonObject): ToolExecutionResult {
        val enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: !isReadingModeEnabled()
        val openSystem = args["openSystemSettings"]?.jsonPrimitive?.booleanOrNull == true
        onSetReadingMode(enabled)
        if (openSystem) {
            val openedNight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                openSafeSettings(Settings.ACTION_NIGHT_DISPLAY_SETTINGS)
            } else false
            if (!openedNight) {
                openSafeSettings(Settings.ACTION_DISPLAY_SETTINGS)
            }
        }
        val stateLabel = if (enabled) "ON" else "OFF"
        return ToolExecutionResult(
            "Reading Mode (Eye-Comfort warm amber filter) turned $stateLabel.",
            "reading mode $stateLabel"
        )
    }

    private fun executeVibrateMode(args: JsonObject): ToolExecutionResult {
        val enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndGranted = runCatching { nm?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)
        if (!dndGranted) {
            openSafeSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            return ToolExecutionResult(
                "Do Not Disturb Policy Access permission is required to switch ringer to Vibrate/Normal. I opened DND Policy Access Settings.",
                "DND access required",
                isError = true
            )
        }
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult("AudioManager unavailable.", "audio unavailable", isError = true)
        return runCatching {
            am.ringerMode = if (enabled) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            val label = if (enabled) "Vibrate Mode ON" else "Normal Ringer Mode ON"
            ToolExecutionResult(label, label.lowercase())
        }.getOrElse { err ->
            ToolExecutionResult("Failed to change vibrate mode: ${err.localizedMessage ?: "unknown error"}", "vibrate failed", isError = true)
        }
    }

    private fun executeUltraBatterySaver(args: JsonObject): ToolExecutionResult {
        val enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: !isUltraBatterySaverEnabled()
        val threshold = args["thresholdPercent"]?.jsonPrimitive?.intOrNull
        val appliedThreshold = onSetUltraBatterySaver(enabled, threshold)
        val status = if (enabled) "ON" else "OFF"
        return ToolExecutionResult(
            "Ultra Battery Saver turned $status (auto-trigger threshold: $appliedThreshold%).",
            "ultra saver $status ($appliedThreshold%)"
        )
    }

    private fun executeLockOrientation(args: JsonObject): ToolExecutionResult {
        val locked = args["locked"]?.jsonPrimitive?.booleanOrNull ?: true
        if (!Settings.System.canWrite(appContext)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${appContext.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching {
                if (!VenomAccessibilityService.launchActivityFromBackground(intent)) {
                    appContext.startActivity(intent)
                }
            }
            return ToolExecutionResult(
                "Modify System Settings permission is required to lock/unlock screen orientation. I opened Modify System Settings for Venom Ai.",
                "write settings required",
                isError = true
            )
        }
        return runCatching {
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (locked) 0 else 1
            )
            if (locked) {
                val dm = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                val rot = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
                    ?: run {
                        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                        @Suppress("DEPRECATION")
                        wm?.defaultDisplay?.rotation ?: android.view.Surface.ROTATION_0
                    }
                Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.USER_ROTATION,
                    rot
                )
            }
            val msg = if (locked) "Screen orientation locked." else "Auto-rotate enabled."
            ToolExecutionResult(msg, if (locked) "orientation locked" else "auto-rotate on")
        }.getOrElse { err ->
            ToolExecutionResult("Could not update orientation lock: ${err.localizedMessage ?: "error"}", "orientation failed", isError = true)
        }
    }

    private fun executeWebSearch(args: JsonObject): ToolExecutionResult {
        val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (query.isEmpty()) {
            return ToolExecutionResult("Please specify a search query.", "missing query", isError = true)
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val googleUrl = "https://www.google.com/search?q=$encoded"
        val sources = listOf(SearchSourceLink(title = "Google Search: $query", url = googleUrl))
        onRecordWebSearch(query, sources)
        return ToolExecutionResult(
            "Web search logged for '$query'. Answer the user directly using your live Google Search grounding knowledge and mention the latest verified facts.",
            "Searched: $query"
        )
    }

    private fun openSafeSettings(action: String): Boolean {
        return runCatching {
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            if (!VenomAccessibilityService.launchActivityFromBackground(intent)) {
                appContext.startActivity(intent)
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        data class DarkModeOutcome(
            val verified: Boolean,
            val isError: Boolean,
            val shouldOpenDisplaySettings: Boolean,
            val message: String,
            val chatNotice: String
        )

        /**
         * Pure-JVM honest outcome evaluator for system Dark Mode.
         * NEVER reports verified=true unless system night mode actually matches [requestedDark].
         */
        fun evaluateDarkModeOutcome(
            requestedDark: Boolean,
            beforeSystemDark: Boolean,
            afterSystemDark: Boolean,
            hasWriteSecureSettings: Boolean
        ): DarkModeOutcome {
            val targetLabel = if (requestedDark) "Dark Mode" else "Light Mode"
            return when {
                beforeSystemDark == requestedDark -> DarkModeOutcome(
                    verified = true,
                    isError = false,
                    shouldOpenDisplaySettings = false,
                    message = "System $targetLabel is already ON.",
                    chatNotice = "$targetLabel already active"
                )
                afterSystemDark == requestedDark -> DarkModeOutcome(
                    verified = true,
                    isError = false,
                    shouldOpenDisplaySettings = false,
                    message = "System $targetLabel turned ON.",
                    chatNotice = "system $targetLabel ON"
                )
                !hasWriteSecureSettings -> DarkModeOutcome(
                    verified = false,
                    isError = true,
                    shouldOpenDisplaySettings = true,
                    message = "permission_needed: Android restricts apps from changing system $targetLabel without WRITE_SECURE_SETTINGS. Opened Display Settings — please toggle $targetLabel there or from Quick Settings.",
                    chatNotice = "Display Settings opened"
                )
                else -> DarkModeOutcome(
                    verified = false,
                    isError = true,
                    shouldOpenDisplaySettings = true,
                    message = "not_supported: System $targetLabel did not change after update. Opened Display Settings — please toggle it manually.",
                    chatNotice = "$targetLabel unchanged"
                )
            }
        }

        val SUPPORTED_TOOL_NAMES = setOf(
            "screenshot_capture_tool",
            "battery_saver_mode_tool",
            "dark_mode_tool",
            "mute_on_off_tool",
            "lock_screen_tool",
            "reading_mode_tool",
            "vibrate_mode_tool",
            "ultra_battery_saver_mode_tool",
            "lock_orientation_mode_tool",
            "web_search_tool"
        )
    }
}
