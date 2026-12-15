package com.venomai.free.data.tools

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.graphics.Bitmap
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicLong

class VenomAccessibilityService : AccessibilityService() {

    enum class WhatsAppSendResult {
        VERIFIED_SENT,
        NOT_ON_WHATSAPP,
        SEND_BUTTON_NOT_FOUND_TIMEOUT,
        SERVICE_NOT_RUNNING
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val whatsappPoller = object : Runnable {
        override fun run() {
            val expiresAt = pendingWhatsAppExpiresAtMs.get()
            if (expiresAt == 0L) return

            if (System.currentTimeMillis() > expiresAt) {
                finishWhatsAppAttempt(WhatsAppSendResult.SEND_BUTTON_NOT_FOUND_TIMEOUT)
                return
            }

            if (!tryExecuteWhatsAppAutoSend()) {
                mainHandler.postDelayed(this, WHATSAPP_POLL_INTERVAL_MS)
            }
        }
    }
    private val youtubePoller = object : Runnable {
        override fun run() {
            val expiresAt = pendingYoutubeExpiresAtMs.get()
            if (expiresAt == 0L) return

            if (System.currentTimeMillis() > expiresAt) {
                finishYouTubeAttempt(null)
                return
            }

            if (!tryClickFirstRealYouTubeVideo()) {
                mainHandler.postDelayed(this, YOUTUBE_POLL_INTERVAL_MS)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val now = System.currentTimeMillis()

        // 1. WhatsApp verified auto-send
        val waExpires = pendingWhatsAppExpiresAtMs.get()
        if (waExpires != 0L) {
            if (now > waExpires) {
                finishWhatsAppAttempt(WhatsAppSendResult.SEND_BUTTON_NOT_FOUND_TIMEOUT)
            } else {
                tryExecuteWhatsAppAutoSend()
            }
        }

        // 2. YouTube auto-play (only when explicitly armed by play_youtube)
        val ytExpires = pendingYoutubeExpiresAtMs.get()
        if (ytExpires != 0L) {
            if (now > ytExpires) {
                finishYouTubeAttempt(null)
            } else {
                tryClickFirstRealYouTubeVideo()
            }
        }
    }

    private fun tryExecuteWhatsAppAutoSend(): Boolean {
        val expiresAt = pendingWhatsAppExpiresAtMs.get()
        if (expiresAt == 0L) return true
        val now = System.currentTimeMillis()
        if (now > expiresAt) {
            finishWhatsAppAttempt(WhatsAppSendResult.SEND_BUTTON_NOT_FOUND_TIMEOUT)
            return true
        }

        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return false

        // A. Detect "not on WhatsApp" dialog immediately
        if (hasNotOnWhatsAppDialog(root)) {
            finishWhatsAppAttempt(WhatsAppSendResult.NOT_ON_WHATSAPP)
            return true
        }

        // B. If Send was already tapped, verify the draft actually cleared
        val clickedAt = whatsappSendClickedAtMs
        if (clickedAt > 0L) {
            if (now - clickedAt < 350L) return false
            if (isWhatsAppDraftCleared(root, pkg)) {
                finishWhatsAppAttempt(WhatsAppSendResult.VERIFIED_SENT)
                return true
            }
            // Retry clicking Send up to 3 times if draft is still sitting in the box
            if (now - clickedAt >= 900L && whatsappClickAttempts < 3) {
                whatsappSendClickedAtMs = 0L
            }
            return false
        }

        // C. If chat opened without pre-filling the message text, inject it via ACTION_SET_TEXT
        val expectedMsg = pendingWhatsAppMessage
        val entryNode = findWhatsAppEntryBox(root, pkg)
        if (expectedMsg.isNotBlank() && entryNode != null && isEntryEmptyOrHint(entryNode) && !whatsappTextInjected) {
            val bundle = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, expectedMsg)
            }
            val injected = entryNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)
            if (injected) {
                whatsappTextInjected = true
                return false
            }
        }

        // D. Locate and tap the real Send button (never the Voice Mic button)
        val sendNode = findWhatsAppSendButton(root, pkg) ?: return false
        val clicked = sendNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (clicked) {
            whatsappClickAttempts += 1
            whatsappSendClickedAtMs = System.currentTimeMillis()
        }
        return false
    }

    private fun findWhatsAppEntryBox(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val byId = root.findAccessibilityNodeInfosByViewId("$pkg:id/entry")
        if (!byId.isNullOrEmpty()) return byId.firstOrNull { it.isEnabled } ?: byId.first()
        return null
    }

    private fun isEntryEmptyOrHint(entry: AccessibilityNodeInfo): Boolean {
        val text = entry.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return true
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            entry.hintText?.toString()?.trim().orEmpty()
        } else ""
        if (hint.isNotEmpty() && text.equals(hint, ignoreCase = true)) return true
        return text.equals("Message", ignoreCase = true) ||
            text.equals("Type a message", ignoreCase = true) ||
            text == "मैसेज"
    }

    private fun isWhatsAppDraftCleared(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val entry = findWhatsAppEntryBox(root, pkg)
        if (entry != null && isEntryEmptyOrHint(entry)) return true
        // When message is sent, WhatsApp swaps Send button back to Voice Mic / Camera
        return findWhatsAppSendButton(root, pkg) == null
    }

    private fun hasNotOnWhatsAppDialog(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val combined = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
        if (combined.contains("isn't on whatsapp") ||
            combined.contains("is not on whatsapp") ||
            combined.contains("not on whatsapp") ||
            combined.contains("whatsapp पर नहीं है")
        ) {
            return true
        }
        for (i in 0 until node.childCount) {
            if (hasNotOnWhatsAppDialog(node.getChild(i))) return true
        }
        return false
    }

    private fun tryClickFirstRealYouTubeVideo(): Boolean {
        val expiresAt = pendingYoutubeExpiresAtMs.get()
        if (expiresAt == 0L || System.currentTimeMillis() > expiresAt) return false

        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg != "com.google.android.youtube") return false

        val candidate = findFirstRealYouTubeVideoNode(root) ?: return false
        val clickable = findClickableSelfOrAncestor(candidate) ?: return false
        val title = extractCleanVideoTitle(candidate)

        if (pendingYoutubeExpiresAtMs.compareAndSet(expiresAt, 0L)) {
            mainHandler.removeCallbacks(youtubePoller)
            val clicked = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (clicked) {
                finishYouTubeAttempt(title)
                return true
            } else {
                // Re-arm briefly if click was rejected while list was still animating
                pendingYoutubeExpiresAtMs.set(expiresAt)
            }
        }
        return false
    }

    private fun findFirstRealYouTubeVideoNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null

        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val text = node.text?.toString()?.trim().orEmpty()
        val combined = "$desc $text".trim()

        if (combined.isNotEmpty() && isRealYouTubeVideoDescription(combined)) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            val found = findFirstRealYouTubeVideoNode(child)
            if (found != null) return found
        }
        return null
    }

    private fun isRealYouTubeVideoDescription(raw: String): Boolean {
        val lower = raw.lowercase()
        // Skip Ads, Sponsored, Promoted, and Shorts rows
        if (lower.contains("sponsored") ||
            lower.contains("promoted") ||
            lower.contains("shorts") ||
            lower.contains("प्रायोजित") ||
            lower.contains("विज्ञापन") ||
            Regex("\\bad\\b").containsMatchIn(lower) ||
            lower.startsWith("ad ") ||
            lower.contains("· ad") ||
            lower.contains("advertisement")
        ) {
            return false
        }

        // Real YouTube video cards include views AND duration (English + Hindi + numeric timestamps)
        val hasViews = lower.contains("view") ||
            lower.contains("watching") ||
            lower.contains("बार देखा") ||
            lower.contains("व्यू") ||
            lower.contains("देख रहे")
        val hasDuration = lower.contains("minute") ||
            lower.contains("second") ||
            lower.contains("hour") ||
            lower.contains("मिनट") ||
            lower.contains("सेकंड") ||
            lower.contains("घंट") ||
            Regex("\\b\\d+:\\d{2}\\b").containsMatchIn(lower)

        return hasViews && hasDuration
    }

    private fun extractCleanVideoTitle(node: AccessibilityNodeInfo): String {
        val raw = node.contentDescription?.toString()?.trim()
            ?: node.text?.toString()?.trim()
            ?: "YouTube video"
        // Usually format: "<Title> - <Duration> - Go to channel - <Channel> - <Views> - play video"
        val firstPart = raw.substringBefore(" - ").trim()
        return if (firstPart.length >= 3) firstPart.take(90) else raw.take(90)
    }

    private fun findClickableSelfOrAncestor(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var current = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun isVoiceMicNode(node: AccessibilityNodeInfo): Boolean {
        val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
        return desc.contains("voice") ||
            desc.contains("mic") ||
            desc.contains("record") ||
            desc.contains("वॉइस") ||
            desc.contains("माइक")
    }

    private fun findWhatsAppSendButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val candidateIds = listOf("$pkg:id/send", "$pkg:id/send_container")
        for (id in candidateIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            if (!nodes.isNullOrEmpty()) {
                for (n in nodes) {
                    if (isVoiceMicNode(n)) continue
                    val clickable = findClickableSelfOrAncestor(n)
                    if (clickable != null && !isVoiceMicNode(clickable)) return clickable
                }
            }
        }
        val labels = listOf("Send", "भेजें", "Send message", "Send button", "भेजे")
        for (label in labels) {
            val found = findClickableByContentDescription(root, label)
            if (found != null && found.isEnabled && !isVoiceMicNode(found)) return found
        }
        return null
    }

    private fun findClickableByContentDescription(
        node: AccessibilityNodeInfo?,
        targetDesc: String
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        val desc = node.contentDescription?.toString()
        if (desc != null && desc.equals(targetDesc, ignoreCase = true) && node.isClickable) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findClickableByContentDescription(node.getChild(i), targetDesc)
            if (found != null) return found
        }
        return null
    }

    override fun onInterrupt() {
        finishWhatsAppAttempt(WhatsAppSendResult.SERVICE_NOT_RUNNING)
        finishYouTubeAttempt(null)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        finishWhatsAppAttempt(WhatsAppSendResult.SERVICE_NOT_RUNNING)
        finishYouTubeAttempt(null)
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val WHATSAPP_POLL_INTERVAL_MS = 300L
        private const val YOUTUBE_POLL_INTERVAL_MS = 500L
        private val pendingWhatsAppExpiresAtMs = AtomicLong(0L)
        private val pendingYoutubeExpiresAtMs = AtomicLong(0L)
        @Volatile
        private var pendingWhatsAppMessage: String = ""
        @Volatile
        private var whatsappResultDeferred: CompletableDeferred<WhatsAppSendResult>? = null
        @Volatile
        private var whatsappSendClickedAtMs: Long = 0L
        @Volatile
        private var whatsappClickAttempts: Int = 0
        @Volatile
        private var whatsappTextInjected: Boolean = false
        @Volatile
        private var youtubeResultDeferred: CompletableDeferred<String?>? = null
        @Volatile
        private var instance: VenomAccessibilityService? = null

        fun armAutoSend(windowMs: Long = 15_000L) {
            armWhatsAppAutoSend(expectedMessage = "", windowMs = windowMs)
        }

        fun armWhatsAppAutoSend(
            expectedMessage: String,
            windowMs: Long = 10_000L
        ): CompletableDeferred<WhatsAppSendResult> {
            finishWhatsAppAttempt(WhatsAppSendResult.SEND_BUTTON_NOT_FOUND_TIMEOUT)
            val deferred = CompletableDeferred<WhatsAppSendResult>()
            val svc = instance
            if (svc == null) {
                deferred.complete(WhatsAppSendResult.SERVICE_NOT_RUNNING)
                return deferred
            }
            pendingWhatsAppMessage = expectedMessage.trim()
            whatsappSendClickedAtMs = 0L
            whatsappClickAttempts = 0
            whatsappTextInjected = false
            whatsappResultDeferred = deferred
            pendingWhatsAppExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            svc.mainHandler.removeCallbacks(svc.whatsappPoller)
            svc.mainHandler.postDelayed(svc.whatsappPoller, WHATSAPP_POLL_INTERVAL_MS)
            return deferred
        }

        fun cancelWhatsAppAutoSend() {
            finishWhatsAppAttempt(WhatsAppSendResult.SEND_BUTTON_NOT_FOUND_TIMEOUT)
        }

        private fun finishWhatsAppAttempt(result: WhatsAppSendResult) {
            pendingWhatsAppExpiresAtMs.set(0L)
            pendingWhatsAppMessage = ""
            whatsappSendClickedAtMs = 0L
            whatsappClickAttempts = 0
            whatsappTextInjected = false
            instance?.let { svc ->
                svc.mainHandler.removeCallbacks(svc.whatsappPoller)
            }
            whatsappResultDeferred?.complete(result)
            whatsappResultDeferred = null
        }

        fun armYouTubeAutoPlay(windowMs: Long = 15_000L): CompletableDeferred<String?> {
            finishYouTubeAttempt(null)
            val deferred = CompletableDeferred<String?>()
            youtubeResultDeferred = deferred
            pendingYoutubeExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            instance?.let { svc ->
                svc.mainHandler.removeCallbacks(svc.youtubePoller)
                svc.mainHandler.postDelayed(svc.youtubePoller, YOUTUBE_POLL_INTERVAL_MS)
            }
            return deferred
        }

        private fun finishYouTubeAttempt(title: String?) {
            pendingYoutubeExpiresAtMs.set(0L)
            youtubeResultDeferred?.complete(title)
            youtubeResultDeferred = null
        }

        fun isRunning(): Boolean = instance != null

        fun performYouTubePlayerAction(action: String): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg != "com.google.android.youtube" && pkg != "com.google.android.apps.youtube.music") {
                return false
            }
            val candidateKeywords = when (action.lowercase()) {
                "pause" -> listOf("Pause video", "Pause")
                "resume", "play" -> listOf("Play video", "Play")
                "next" -> listOf("Next video", "Next")
                "previous" -> listOf("Previous video", "Previous")
                else -> return false
            }
            for (kw in candidateKeywords) {
                val node = findNodeContainingDescription(root, kw)
                val clickable = node?.let { svc.findClickableSelfOrAncestor(it) }
                if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
            return false
        }

        private fun findNodeContainingDescription(node: AccessibilityNodeInfo?, keyword: String): AccessibilityNodeInfo? {
            if (node == null) return null
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (desc.contains(keyword, ignoreCase = true)) return node
            for (i in 0 until node.childCount) {
                val found = findNodeContainingDescription(node.getChild(i), keyword)
                if (found != null) return found
            }
            return null
        }

        fun launchActivityFromBackground(intent: Intent): Boolean {
            val svc = instance ?: return false
            return try {
                intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    val pi = PendingIntent.getActivity(
                        svc,
                        (System.currentTimeMillis() and 0x7FFF).toInt(),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    pi.send(svc, 0, null, null, null, null, opts.toBundle())
                } else {
                    svc.startActivity(intent)
                }
                true
            } catch (_: Exception) {
                try {
                    svc.startActivity(intent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }

        fun takeScreenshot(): Boolean {
            val svc = instance ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return runCatching {
                svc.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            }.getOrDefault(false)
        }

        @Volatile
        private var lastScreenshotAtMs: Long = 0L
        @Volatile
        private var lastScreenshotJpeg: ByteArray? = null

        fun captureActiveAppBrief(context: Context): String {
            val svc = instance ?: return "Accessibility OFF"
            val root = runCatching {
                svc.windows
                    ?.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
                    ?.sortedByDescending { it.layer }
                    ?.mapNotNull { it.root }
                    ?.firstOrNull { it.packageName?.toString() != context.packageName }
                    ?: svc.rootInActiveWindow
            }.getOrNull() ?: return "Home / Idle"
            val pkg = root.packageName?.toString().orEmpty().ifBlank { return "Home / Idle" }
            val label = runCatching {
                val ai = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(ai).toString().trim()
            }.getOrNull().orEmpty().ifBlank { pkg }
            return "$label ($pkg)"
        }

        fun captureScreenSummary(maxElements: Int = 65): String {
            val svc = instance ?: return "Venom Accessibility Service is not running."
            return ScreenVisionManager.captureScreenSummary(svc, maxElements)
        }

        suspend fun captureScreenJpegFast(maxDim: Int = 1080, quality: Int = 82): ByteArray? {
            val svc = instance ?: return null
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val now = System.currentTimeMillis()
            val cached = lastScreenshotJpeg
            if (cached != null && (now - lastScreenshotAtMs) < 1_150L) {
                return cached
            }
            val deferred = CompletableDeferred<ByteArray?>()
            return try {
                svc.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    svc.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            var hwBitmap: Bitmap? = null
                            var swBitmap: Bitmap? = null
                            var scaled: Bitmap? = null
                            try {
                                val buffer = screenshot.hardwareBuffer
                                val colorSpace = screenshot.colorSpace
                                hwBitmap = Bitmap.wrapHardwareBuffer(buffer, colorSpace)
                                buffer.close()
                                if (hwBitmap == null) {
                                    deferred.complete(null)
                                    return
                                }
                                swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                val src = swBitmap ?: hwBitmap
                                val w = src.width
                                val h = src.height
                                val target = if (maxOf(w, h) > maxDim && maxOf(w, h) > 0) {
                                    val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
                                    val nw = (w * ratio).toInt().coerceAtLeast(1)
                                    val nh = (h * ratio).toInt().coerceAtLeast(1)
                                    Bitmap.createScaledBitmap(src, nw, nh, true).also { scaled = it }
                                } else {
                                    src
                                }
                                val out = ByteArrayOutputStream(64 * 1024)
                                target.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 95), out)
                                val bytes = out.toByteArray()
                                lastScreenshotAtMs = System.currentTimeMillis()
                                lastScreenshotJpeg = bytes
                                deferred.complete(bytes)
                            } catch (_: Throwable) {
                                deferred.complete(null)
                            } finally {
                                if (scaled != null && scaled !== swBitmap && scaled !== hwBitmap) {
                                    runCatching { scaled?.recycle() }
                                }
                                if (swBitmap != null && swBitmap !== hwBitmap) {
                                    runCatching { swBitmap?.recycle() }
                                }
                                runCatching { hwBitmap?.recycle() }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            deferred.complete(null)
                        }
                    }
                )
                withTimeoutOrNull(1800L) { deferred.await() }
            } catch (_: Throwable) {
                null
            }
        }

        fun performScreenAction(
            action: String,
            targetLabel: String? = null,
            text: String = "",
            direction: String = "down",
            x: Int? = null,
            y: Int? = null
        ): Boolean {
            val svc = instance ?: return false
            return when (action.trim().lowercase()) {
                "tap", "click" -> when {
                    !targetLabel.isNullOrBlank() -> ScreenVisionManager.tapElementByLabel(svc, targetLabel, longPress = false)
                    x != null && y != null -> ScreenVisionManager.tapByCoordinates(svc, x, y, longPress = false)
                    else -> false
                }
                "long_press", "long_click" -> when {
                    !targetLabel.isNullOrBlank() -> ScreenVisionManager.tapElementByLabel(svc, targetLabel, longPress = true)
                    x != null && y != null -> ScreenVisionManager.tapByCoordinates(svc, x, y, longPress = true)
                    else -> false
                }
                "type", "input", "set_text" -> ScreenVisionManager.typeTextIntoTarget(svc, targetLabel, text)
                "scroll", "swipe" -> ScreenVisionManager.scrollDirection(svc, direction)
                "back", "home", "recents", "overview" -> ScreenVisionManager.performGlobalNavigation(svc, action)
                else -> false
            }
        }

        fun lockScreen(): Boolean {
            val svc = instance ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return runCatching {
                svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }.getOrDefault(false)
        }

        fun isServiceEnabled(context: Context): Boolean {
            val expected = ComponentName(context, VenomAccessibilityService::class.java).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabledServices.split(':').any {
                it.equals(expected, ignoreCase = true) ||
                    it.endsWith("/.data.tools.VenomAccessibilityService", ignoreCase = true)
            }
        }
    }
}
