package com.venomai.free.data.tools

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.venomai.free.automation.ScreenVisionPrivacyGuard
import com.venomai.free.automation.ThermalCoolingEngine
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.overlay.edge.EdgeVisionOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pure-JVM FIFO audio buffer used during Wake Word -> Gemini Live WebSocket handshake
 * so commands spoken in the same breath after "Hey Venom" are never dropped.
 */
class PreReadyAudioBuffer(
    private val maxBytes: Int = DEFAULT_MAX_BYTES // ~2.5s @ 16kHz 16-bit mono PCM (32,000 B/s)
) {
    private val lock = Any()
    private val chunks = ArrayDeque<ByteArray>()
    private var totalBytes = 0

    fun enqueue(pcmChunk: ByteArray) {
        if (pcmChunk.isEmpty()) return
        synchronized(lock) {
            val copy = pcmChunk.copyOf()
            if (copy.size >= maxBytes) {
                chunks.clear()
                chunks.addLast(copy.copyOfRange(copy.size - maxBytes, copy.size))
                totalBytes = maxBytes
                return
            }
            while (totalBytes + copy.size > maxBytes && chunks.isNotEmpty()) {
                val dropped = chunks.removeFirst()
                totalBytes -= dropped.size
            }
            chunks.addLast(copy)
            totalBytes += copy.size
        }
    }

    fun drainAll(): List<ByteArray> = synchronized(lock) {
        val out = ArrayList<ByteArray>(chunks.size)
        while (chunks.isNotEmpty()) {
            out.add(chunks.removeFirst())
        }
        totalBytes = 0
        out
    }

    fun clear() = synchronized(lock) {
        chunks.clear()
        totalBytes = 0
    }

    fun bufferedBytes(): Int = synchronized(lock) { totalBytes }

    companion object {
        const val DEFAULT_MAX_BYTES = 80_000 // 2.5 seconds @ 16kHz mono 16-bit PCM
    }
}

enum class ScreenVisionVoiceAction {
    START_WATCH,
    STOP_WATCHING,
    SLEEP,
    DESCRIBE_SCREEN,
    STATUS,
    UNKNOWN
}

data class ScreenVisionGateDecision(
    val allowed: Boolean,
    val shouldHideOverlay: Boolean,
    val shouldAutoPause: Boolean,
    val reason: String
)

/**
 * Pure-JVM policy & intent parser shared by WakeWordForegroundService and VenomViewModel.
 */
object ScreenVisionPolicyHelper {

    fun parseAction(rawAction: String?): ScreenVisionVoiceAction {
        val norm = rawAction?.trim()?.lowercase().orEmpty()
        return when (norm) {
            "start_watch", "start", "on", "enable", "wake_up", "wake", "resume", "watch" ->
                ScreenVisionVoiceAction.START_WATCH
            "stop_watching", "privacy_stop", "stop", "off", "disable", "pause" ->
                ScreenVisionVoiceAction.STOP_WATCHING
            "sleep" ->
                ScreenVisionVoiceAction.SLEEP
            "describe", "capture", "read", "read_screen" ->
                ScreenVisionVoiceAction.DESCRIBE_SCREEN
            "status" ->
                ScreenVisionVoiceAction.STATUS
            else ->
                ScreenVisionVoiceAction.UNKNOWN
        }
    }

    /**
     * Resolves companion action safely: if the model accidentally maps a
     * "screen dekhna band karo" / "stop screen vision" utterance to "sleep",
     * reroute to STOP_WATCHING so the microphone stays 100% active.
     */
    fun resolveAction(rawAction: String?, lastUserUtterance: String?): ScreenVisionVoiceAction {
        val parsed = parseAction(rawAction)
        if (parsed == ScreenVisionVoiceAction.SLEEP &&
            com.venomai.free.data.wakeword.WakeWordMatcher.isScreenVisionStopUtterance(lastUserUtterance) &&
            !com.venomai.free.data.wakeword.WakeWordMatcher.isExplicitSleepUtterance(lastUserUtterance)
        ) {
            return ScreenVisionVoiceAction.STOP_WATCHING
        }
        return parsed
    }

    fun evaluateWatchGate(
        isDeviceLocked: Boolean,
        sensitiveAppLabel: String?,
        accessibilityRunning: Boolean,
        remoteDisabled: Boolean = false,
        manualOffLock: Boolean = false
    ): ScreenVisionGateDecision {
        return when {
            remoteDisabled -> ScreenVisionGateDecision(
                allowed = false,
                shouldHideOverlay = true,
                shouldAutoPause = true,
                reason = "Screen Vision is paused globally by runtime policy."
            )
            manualOffLock -> ScreenVisionGateDecision(
                allowed = false,
                shouldHideOverlay = true,
                shouldAutoPause = false,
                reason = "Screen Vision is currently turned OFF."
            )
            isDeviceLocked -> ScreenVisionGateDecision(
                allowed = false,
                shouldHideOverlay = true,
                shouldAutoPause = true,
                reason = "Screen Vision paused while the phone is locked."
            )
            !sensitiveAppLabel.isNullOrBlank() -> ScreenVisionGateDecision(
                allowed = false,
                shouldHideOverlay = true,
                shouldAutoPause = true,
                reason = "Screen Vision paused for privacy on $sensitiveAppLabel."
            )
            !accessibilityRunning -> ScreenVisionGateDecision(
                allowed = false,
                shouldHideOverlay = true,
                shouldAutoPause = false,
                reason = "Accessibility Service permission is needed before Screen Vision can capture the screen."
            )
            else -> ScreenVisionGateDecision(
                allowed = true,
                shouldHideOverlay = false,
                shouldAutoPause = false,
                reason = "Screen Vision active."
            )
        }
    }

    /**
     * Full parity with Main App Live session: Google Search stays enabled on normal Live connects
     * and disables only when falling back after a quota/compatibility error.
     */
    fun shouldEnableGoogleSearch(isFallbackRetry: Boolean): Boolean = !isFallbackRetry

    /**
     * Prevents looping permission prompts inside Wake Word sessions.
     */
    fun shouldPromptPermissionOnce(
        permissionKey: String,
        alreadyPrompted: MutableSet<String>
    ): Boolean {
        if (permissionKey.isBlank()) return false
        return alreadyPrompted.add(permissionKey)
    }
}

/**
 * Pure-JVM helpers for screenshot error diagnostics, safe retry policy, and
 * vision-model fallback formatting (zero Android imports).
 */
object ScreenCaptureErrorHelper {
    const val ERROR_INTERNAL = 1
    const val ERROR_NO_ACCESSIBILITY_ACCESS = 2
    const val ERROR_INTERVAL_TIME_SHORT = 3
    const val ERROR_INVALID_DISPLAY = 4
    const val ERROR_INVALID_WINDOW = 5
    const val ERROR_SECURE_WINDOW = 6
    const val MAX_WEBSOCKET_JPEG_BYTES = 220 * 1024

    fun describeScreenshotError(errorCode: Int): String = when (errorCode) {
        ERROR_INTERNAL -> "Android internal screenshot error (code 1)"
        ERROR_NO_ACCESSIBILITY_ACCESS -> "Accessibility screenshot permission denied (code 2)"
        ERROR_INTERVAL_TIME_SHORT -> "Screenshot requested too quickly — rate-limited by Android (code 3)"
        ERROR_INVALID_DISPLAY -> "Target display unavailable for screenshot (code 4)"
        ERROR_INVALID_WINDOW -> "Active window cannot be captured right now (code 5)"
        ERROR_SECURE_WINDOW -> "Current screen is protected (FLAG_SECURE window, code 6)"
        else -> "Screenshot failed with Android error code $errorCode"
    }

    fun shouldRetryScreenshotError(errorCode: Int): Boolean =
        errorCode == ERROR_INTERVAL_TIME_SHORT

    fun formatVisionFallbackNote(fallbackModelId: String): String {
        val cleanModel = fallbackModelId.trim()
        return if (cleanModel.isNotEmpty()) {
            "Switched to vision-capable model ($cleanModel) for this request because the active voice model did not accept the image frame."
        } else {
            "Switched to a vision-capable model for this request because the active voice model did not accept the image frame."
        }
    }

    fun buildGreetingVisionHint(
        isScreenLocked: Boolean,
        accessibilityRunning: Boolean,
        isScreenVisionBlocked: Boolean,
        blockSummary: String
    ): String = when {
        isScreenLocked ->
            " The phone screen is currently locked, so stay voice-only until unlocked."
        !accessibilityRunning ->
            " Accessibility Service permission is currently OFF, so you cannot see the screen yet. If the user asks what is on screen, politely ask them to enable Venom Accessibility Service — never call it a system error."
        isScreenVisionBlocked ->
            " Screen Vision is currently paused/OFF (${blockSummary.take(120)}). If asked what is on screen, explain that politely — never call it a system error."
        else ->
            " Accessibility screen awareness is ready (call read_screen_tool when asked what is on screen)."
    }
}

/**
 * Shared Screen Vision controller usable directly from WakeWordForegroundService (even when
 * MainActivity is closed) and synchronized with EdgeVisionOverlayController + ScreenVisionPrivacyGuard.
 */
object ScreenVisionSessionBridge {
    private const val TAG = "ScreenVisionBridge"

    fun isDeviceLockedOrScreenOff(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val screenOn = runCatching { pm?.isInteractive != false }.getOrDefault(true)
        if (!screenOn) return true
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return runCatching { km?.isKeyguardLocked == true }.getOrDefault(false)
    }

    fun launchAccessibilitySettingsOnce(
        context: Context,
        alreadyPrompted: MutableSet<String>
    ): Boolean {
        if (!ScreenVisionPolicyHelper.shouldPromptPermissionOnce("accessibility_screen_vision", alreadyPrompted)) {
            return false
        }
        return runCatching {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse { e ->
            Log.w(TAG, "Unable to open Accessibility settings from background", e)
            false
        }
    }

    fun launchOverlayPermissionOnce(
        context: Context,
        alreadyPrompted: MutableSet<String>
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)) return false
        if (!ScreenVisionPolicyHelper.shouldPromptPermissionOnce("overlay_screen_vision", alreadyPrompted)) {
            return false
        }
        return runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse { e ->
            Log.w(TAG, "Unable to open Overlay permission settings", e)
            false
        }
    }

    fun stopAndHide(liveClient: GeminiLiveClient? = null) {
        ScreenVisionPrivacyGuard.userManualOffLock = true
        ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
        ScreenVisionPrivacyGuard.pausedSensitiveApp = null
        liveClient?.isVideoStreamingAllowed = false
        EdgeVisionOverlayController.hide()
    }

    fun autoPauseForPrivacyOrLock(liveClient: GeminiLiveClient? = null, sensitiveAppLabel: String? = null) {
        if (!sensitiveAppLabel.isNullOrBlank()) {
            ScreenVisionPrivacyGuard.pausedSensitiveApp = sensitiveAppLabel
        }
        liveClient?.isVideoStreamingAllowed = false
        EdgeVisionOverlayController.hide()
    }

    fun handleWakeWordCompanionAction(
        context: Context,
        rawAction: String?,
        liveClient: GeminiLiveClient?,
        alreadyPrompted: MutableSet<String>,
        onStartCapture: () -> Unit,
        onStopCapture: () -> Unit,
        onSleepRequested: () -> Unit,
        lastUserUtterance: String = ""
    ): ToolExecutionResult {
        return when (ScreenVisionPolicyHelper.resolveAction(rawAction, lastUserUtterance)) {
            ScreenVisionVoiceAction.START_WATCH -> {
                val accRunning = VenomAccessibilityService.isRunning()
                val currentApp = if (accRunning) {
                    runCatching { VenomAccessibilityService.captureActiveAppBrief(context) }.getOrDefault("")
                } else ""
                val sensitive = ScreenVisionPrivacyGuard.detectSensitiveApp(currentApp)
                val gate = ScreenVisionPolicyHelper.evaluateWatchGate(
                    isDeviceLocked = isDeviceLockedOrScreenOff(context),
                    sensitiveAppLabel = sensitive,
                    accessibilityRunning = accRunning,
                    remoteDisabled = ScreenVisionPrivacyGuard.remoteScreenVisionDisabled,
                    manualOffLock = false
                )
                if (!gate.allowed) {
                    if (!accRunning) {
                        val opened = launchAccessibilitySettingsOnce(context, alreadyPrompted)
                        val hint = if (opened) {
                            "Screen Vision needs Accessibility Service permission. I opened the settings screen once — please enable Venom Accessibility Service and try again."
                        } else {
                            "Screen Vision needs Accessibility Service permission. Enable Venom Accessibility Service in Android Settings, then say 'screen vision on'."
                        }
                        return ToolExecutionResult(hint, "Accessibility required", isError = true)
                    }
                    autoPauseForPrivacyOrLock(liveClient, sensitive)
                    return ToolExecutionResult(gate.reason, "Screen Vision paused", isError = false)
                }

                ScreenVisionPrivacyGuard.userManualOffLock = false
                ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
                ScreenVisionPrivacyGuard.pausedSensitiveApp = null
                ThermalCoolingEngine.screenVisionThermalPaused = false
                liveClient?.isVideoStreamingAllowed = true
                val overlayOk = EdgeVisionOverlayController.showPersistentForScreenVision(context)
                if (!overlayOk) {
                    launchOverlayPermissionOnce(context, alreadyPrompted)
                }
                liveClient?.injectSilentContext(
                    "[SCREEN VISION ON]: Real frame capture and the 4-side neon border with 'Watching Screen' pill are active. Describe only what appears in live frames."
                )
                onStartCapture()
                ToolExecutionResult(
                    responseText = if (overlayOk) {
                        "Screen vision started. Watching your screen with the 4-side neon border active."
                    } else {
                        "Screen vision started. Grant Display Over Other Apps permission once to show the 4-side neon border."
                    },
                    chatNotice = "Screen Vision ON"
                )
            }

            ScreenVisionVoiceAction.STOP_WATCHING -> {
                onStopCapture()
                stopAndHide(liveClient)
                liveClient?.injectSilentContext(
                    "[SCREEN VISION OFF]: User stopped Screen Vision. Only screen watching and neon border are OFF; microphone stays fully active. Do not guess screen content."
                )
                ToolExecutionResult("Screen vision stopped.", "Screen Vision OFF")
            }

            ScreenVisionVoiceAction.SLEEP -> {
                onStopCapture()
                autoPauseForPrivacyOrLock(liveClient)
                onSleepRequested()
                ToolExecutionResult("Going to sleep now.", "Sleeping")
            }

            ScreenVisionVoiceAction.STATUS -> {
                val acc = VenomAccessibilityService.isRunning()
                val blocked = ScreenVisionPrivacyGuard.isScreenVisionBlocked()
                val overlay = EdgeVisionOverlayController.isShowing()
                ToolExecutionResult(
                    "Screen Vision status: blocked=$blocked, overlayShowing=$overlay, accessibilityRunning=$acc, sensitiveApp=${ScreenVisionPrivacyGuard.pausedSensitiveApp ?: "none"}.",
                    "Screen Vision status"
                )
            }

            else -> ToolExecutionResult(
                "Invalid action '${rawAction.orEmpty()}'. Use: start_watch, stop_watching, sleep, or status.",
                "Invalid action",
                isError = true
            )
        }
    }

    fun startWakeWordCaptureLoop(
        context: Context,
        scope: CoroutineScope,
        getLiveClient: () -> GeminiLiveClient?,
        isVisionWanted: () -> Boolean,
        onLog: (String) -> Unit = {}
    ): Job = scope.launch {
        var lastSignature = 0L
        var unchangedStreak = 0
        var lastSensitiveApp: String? = null
        var lastPausedLogged = false
        var lastActiveApp = ""
        var lastUiSummaryAtMs = 0L

        while (isVisionWanted()) {
            val client = getLiveClient()
            if (client == null || !client.isConnected()) {
                delay(1500L)
                continue
            }
            val accRunning = VenomAccessibilityService.isRunning()
            val locked = isDeviceLockedOrScreenOff(context)
            val currentApp = if (!locked && accRunning) {
                runCatching { VenomAccessibilityService.captureActiveAppBrief(context) }.getOrDefault("")
            } else ""
            val sensitive = if (!locked) ScreenVisionPrivacyGuard.detectSensitiveApp(currentApp) else null
            val gate = ScreenVisionPolicyHelper.evaluateWatchGate(
                isDeviceLocked = locked,
                sensitiveAppLabel = sensitive,
                accessibilityRunning = accRunning,
                remoteDisabled = ScreenVisionPrivacyGuard.remoteScreenVisionDisabled,
                manualOffLock = ScreenVisionPrivacyGuard.userManualOffLock
            )

            if (!gate.allowed) {
                autoPauseForPrivacyOrLock(client, sensitive)
                if (sensitive != lastSensitiveApp || !lastPausedLogged) {
                    lastSensitiveApp = sensitive
                    lastPausedLogged = true
                    onLog("Auto-paused: ${gate.reason}")
                    client.injectSilentContext("[PRIVACY AUTO-PAUSE]: ${gate.reason} Do NOT describe this screen.")
                }
                delay(2500L)
                continue
            }

            if (lastPausedLogged) {
                lastPausedLogged = false
                lastSensitiveApp = null
                ScreenVisionPrivacyGuard.pausedSensitiveApp = null
                client.isVideoStreamingAllowed = true
                EdgeVisionOverlayController.showPersistentForScreenVision(context)
                onLog("Resumed Screen Vision after sensitive app/lock cleared")
            }

            client.isVideoStreamingAllowed = true
            if (!EdgeVisionOverlayController.isShowing()) {
                EdgeVisionOverlayController.showPersistentForScreenVision(context)
            }

            val thermalTempC = ThermalCoolingEngine.snapshot.value.tempCelsius
            val svCfg = com.venomai.free.automation.ThermalVisionCadencePolicy.screenVisionConfig(
                tempCelsius = thermalTempC,
                thermalPausedFlag = ThermalCoolingEngine.screenVisionThermalPaused,
                unchangedStreak = unchangedStreak,
                privacyStopped = false
            )
            if (svCfg.shouldPause) {
                onLog("Thermal guard paused Screen Vision (${thermalTempC}C)")
                delay(svCfg.nextDelayMs)
                continue
            }
            val appChanged = currentApp.isNotBlank() && currentApp != lastActiveApp
            if (appChanged) {
                lastActiveApp = currentApp
                unchangedStreak = 0
            }
            val jpeg = runCatching {
                VenomAccessibilityService.captureScreenJpegFast(maxDim = svCfg.maxDim, quality = svCfg.jpegQuality)
            }.getOrNull()
            if (jpeg != null && jpeg.isNotEmpty()) {
                var sig = jpeg.size.toLong() * 31L
                val step = (jpeg.size / 32).coerceAtLeast(1)
                var idx = 0
                while (idx < jpeg.size) {
                    sig = sig * 131L + (jpeg[idx].toInt() and 0xFF)
                    idx += step
                }
                if (sig != lastSignature || appChanged) {
                    lastSignature = sig
                    unchangedStreak = 0
                    val sent = client.sendVideoFrame(jpeg, bypassCameraGate = false)
                    val nowMs = System.currentTimeMillis()
                    if (sent && com.venomai.free.automation.ThermalVisionCadencePolicy.shouldInjectUiSummary(appChanged, nowMs, lastUiSummaryAtMs)) {
                        lastUiSummaryAtMs = nowMs
                        val uiSummary = runCatching {
                            VenomAccessibilityService.captureScreenSummary(maxElements = 45)
                        }.getOrDefault("")
                        if (uiSummary.isNotBlank()) {
                            client.injectSilentContext("[LIVE SCREEN UI SUMMARY]:\n${uiSummary.take(1800)}")
                        }
                    }
                } else {
                    unchangedStreak = (unchangedStreak + 1).coerceAtMost(4)
                }
            }
            val postCfg = com.venomai.free.automation.ThermalVisionCadencePolicy.screenVisionConfig(
                tempCelsius = ThermalCoolingEngine.snapshot.value.tempCelsius,
                thermalPausedFlag = ThermalCoolingEngine.screenVisionThermalPaused,
                unchangedStreak = unchangedStreak,
                privacyStopped = false
            )
            delay(postCfg.nextDelayMs)
        }
    }
}
