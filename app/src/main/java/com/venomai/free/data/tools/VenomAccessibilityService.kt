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
import com.venomai.free.automation.AccessibilityControlPolicy
import com.venomai.free.automation.HumanAccessibilityControlStore
import com.venomai.free.automation.PendingSafetyAction
import com.venomai.free.automation.SafetyDecision
import com.venomai.free.automation.SafetyEventLogEntry
import com.venomai.free.automation.VoiceConfirmationDecision
import android.graphics.Bitmap
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.venomai.free.wavoice.WhatsAppVoiceNoteEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicLong

class VenomAccessibilityService : AccessibilityService() {

    enum class WhatsAppSendResult {
        VERIFIED_SENT,
        NOT_ON_WHATSAPP,
        SEND_BUTTON_NOT_FOUND_TIMEOUT,
        SERVICE_NOT_RUNNING
    }

    enum class WhatsAppDeleteResult {
        DELETED_FOR_EVERYONE,
        DELETED_FOR_ME,
        DELETE_FOR_EVERYONE_UNAVAILABLE,
        MESSAGE_NOT_FOUND_TIMEOUT,
        SERVICE_NOT_RUNNING
    }

    enum class PlayStoreInstallResult {
        INSTALL_STARTED,
        ALREADY_INSTALLED,
        BUTTON_NOT_FOUND_TIMEOUT,
        SERVICE_NOT_RUNNING
    }

    enum class YouTubeChannelSubResult {
        SUBSCRIBED_BELL_ALL,
        SUBSCRIBED_BELL_SKIPPED,
        ALREADY_SUBSCRIBED_BELL_ALL,
        UNSUBSCRIBED,
        NOT_SUBSCRIBED,
        CHANNEL_NOT_FOUND_TIMEOUT,
        SERVICE_NOT_RUNNING
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var faceGuardReceiver: com.venomai.free.facelock.ScreenUnlockFaceGuardReceiver? = null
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
    private val playStorePoller = object : Runnable {
        override fun run() {
            val exp = pendingPlayStoreExpiresAtMs.get()
            if (exp == 0L) return
            if (System.currentTimeMillis() > exp) {
                finishPlayStoreAttempt(PlayStoreInstallResult.BUTTON_NOT_FOUND_TIMEOUT)
                return
            }
            if (!tryExecutePlayStoreAutoInstall()) {
                mainHandler.postDelayed(this, 450L)
            }
        }
    }

    private val selfUpdatePoller = object : Runnable {
        override fun run() {
            val exp = pendingSelfUpdateExpiresAtMs.get()
            if (exp == 0L) return
            if (System.currentTimeMillis() > exp) {
                pendingSelfUpdateExpiresAtMs.set(0L)
                return
            }
            if (!tryExecuteSelfUpdateTap()) {
                mainHandler.postDelayed(this, 400L)
            }
        }
    }

    private fun tryExecuteSelfUpdateTap(): Boolean {
        val pkg = rootInActiveWindow?.packageName?.toString().orEmpty()
        val isPackageInstaller = pkg in setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.oplus.packageinstaller",
            "com.coloros.packageinstaller"
        )
        if (!isPackageInstaller) return false
        val root = rootInActiveWindow ?: return false
        val targets = listOf("Update", "Install", "Install anyway", "अपडेट करें", "इंस्टॉल करें")
        for (label in targets) {
            if (ScreenVisionManager.tapElementByLabel(this, label, longPress = false)) {
                pendingSelfUpdateExpiresAtMs.set(0L)
                mainHandler.removeCallbacks(selfUpdatePoller)
                return true
            }
        }
        return false
    }

    private val uninstallPoller = object : Runnable {
        override fun run() {
            val exp = pendingUninstallExpiresAtMs.get()
            if (exp == 0L) return
            if (System.currentTimeMillis() > exp) {
                finishUninstallAttempt(false)
                return
            }
            if (!tryExecuteUninstallConfirm()) {
                mainHandler.postDelayed(this, 350L)
            }
        }
    }

    private val waDeletePoller = object : Runnable {
        override fun run() {
            val exp = pendingWaDeleteExpiresAtMs.get()
            if (exp == 0L) return
            if (System.currentTimeMillis() > exp) {
                finishWaDeleteAttempt(WhatsAppDeleteResult.MESSAGE_NOT_FOUND_TIMEOUT)
                return
            }
            if (!tryExecuteWhatsAppDelete()) {
                mainHandler.postDelayed(this, 400L)
            }
        }
    }

    private val ytSubPoller = object : Runnable {
        override fun run() {
            val exp = pendingYtSubExpiresAtMs.get()
            if (exp == 0L) return
            if (System.currentTimeMillis() > exp) {
                finishYtSubAttempt(YouTubeChannelSubResult.CHANNEL_NOT_FOUND_TIMEOUT)
                return
            }
            if (!tryExecuteYouTubeChannelSub()) {
                mainHandler.postDelayed(this, 450L)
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
        if (faceGuardReceiver == null) {
            runCatching {
                val r = com.venomai.free.facelock.ScreenUnlockFaceGuardReceiver()
                val filter = android.content.IntentFilter().apply {
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(Intent.ACTION_SCREEN_ON)
                }
                androidx.core.content.ContextCompat.registerReceiver(
                    this,
                    r,
                    filter,
                    androidx.core.content.ContextCompat.RECEIVER_EXPORTED
                )
                faceGuardReceiver = r
            }
        }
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

    private fun tryExecutePlayStoreAutoInstall(): Boolean {
        val exp = pendingPlayStoreExpiresAtMs.get()
        if (exp == 0L) return true
        if (System.currentTimeMillis() > exp) {
            finishPlayStoreAttempt(PlayStoreInstallResult.BUTTON_NOT_FOUND_TIMEOUT)
            return true
        }
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg != "com.android.vending") return false

        // 1. Check if Install button is already visible
        val installLabels = listOf("Install", "इंस्टॉल करें", "Get")
        for (lbl in installLabels) {
            val btn = findClickableByTextOrDesc(root, lbl)
            if (btn != null && btn.isEnabled) {
                val clicked = btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    finishPlayStoreAttempt(PlayStoreInstallResult.INSTALL_STARTED)
                    return true
                }
            }
        }

        // 2. Check if already installed ("Open" / "Uninstall" visible on app detail page)
        val openBtn = findClickableByTextOrDesc(root, "Uninstall") ?: findClickableByTextOrDesc(root, "अनइंस्टॉल करें")
        if (openBtn != null) {
            finishPlayStoreAttempt(PlayStoreInstallResult.ALREADY_INSTALLED)
            return true
        }

        // 3. On search results list, tap the top matching app row once to open detail page
        val targetApp = pendingPlayStoreAppName
        if (targetApp.isNotBlank() && !playStoreOpenedResultCard) {
            val matchNode = findNodeContainingText(root, targetApp)
            val clickable = findClickableSelfOrAncestor(matchNode)
            if (clickable != null) {
                if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    playStoreOpenedResultCard = true
                }
            }
        }
        return false
    }

    private fun tryExecuteUninstallConfirm(): Boolean {
        val exp = pendingUninstallExpiresAtMs.get()
        if (exp == 0L) return true
        if (System.currentTimeMillis() > exp) {
            finishUninstallAttempt(false)
            return true
        }
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (!pkg.contains("packageinstaller", ignoreCase = true) && !pkg.contains("permissioncontroller", ignoreCase = true)) {
            return false
        }
        val confirmLabels = listOf("OK", "Uninstall", "ठीक है", "अनइंस्टॉल करें")
        for (lbl in confirmLabels) {
            val btn = findClickableByTextOrDesc(root, lbl)
            if (btn != null && btn.isEnabled) {
                if (btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    finishUninstallAttempt(true)
                    return true
                }
            }
        }
        return false
    }

    private fun tryExecuteWhatsAppDelete(): Boolean {
        val exp = pendingWaDeleteExpiresAtMs.get()
        if (exp == 0L) return true
        if (System.currentTimeMillis() > exp) {
            finishWaDeleteAttempt(WhatsAppDeleteResult.MESSAGE_NOT_FOUND_TIMEOUT)
            return true
        }
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return false

        // Stage 3: Delete confirmation dialog is open -> click Delete for everyone / Delete for me
        if (waDeleteStage == 2) {
            val dfeBtn = findClickableByTextOrDesc(root, "Delete for everyone")
                ?: findClickableByTextOrDesc(root, "सभी के लिए मिटाएँ")
            val dfmBtn = findClickableByTextOrDesc(root, "Delete for me")
                ?: findClickableByTextOrDesc(root, "मेरे लिए मिटाएँ")

            if (pendingWaDeleteForEveryone) {
                if (dfeBtn != null && dfeBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    finishWaDeleteAttempt(WhatsAppDeleteResult.DELETED_FOR_EVERYONE)
                    return true
                }
                if (dfmBtn != null) {
                    // Dialog is open, but "Delete for everyone" is not offered
                    finishWaDeleteAttempt(WhatsAppDeleteResult.DELETE_FOR_EVERYONE_UNAVAILABLE)
                    return true
                }
            } else {
                if (dfmBtn != null && dfmBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    finishWaDeleteAttempt(WhatsAppDeleteResult.DELETED_FOR_ME)
                    return true
                }
            }
            return false
        }

        // Stage 2: Message selected -> click top toolbar Delete trash icon
        if (waDeleteStage == 1) {
            val delById = root.findAccessibilityNodeInfosByViewId("$pkg:id/menuitem_delete")
                ?.firstOrNull { it.isEnabled }
            val delBtn = findClickableSelfOrAncestor(delById)
                ?: findClickableByTextOrDesc(root, "Delete")
                ?: findClickableByTextOrDesc(root, "मिटाएँ")
            if (delBtn != null && delBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                waDeleteStage = 2
                return false
            }
            return false
        }

        // Stage 1: Find target message bubble (matching text or bottom-most message) and LONG CLICK it
        val msgNodes = root.findAccessibilityNodeInfosByViewId("$pkg:id/message_text").orEmpty()
        if (msgNodes.isEmpty()) return false
        val targetQuery = pendingWaDeleteText
        val targetNode = if (targetQuery.isNotBlank()) {
            msgNodes.lastOrNull { it.text?.toString()?.contains(targetQuery, ignoreCase = true) == true }
                ?: msgNodes.last()
        } else {
            msgNodes.last()
        }
        val longClickable = findLongClickableSelfOrAncestor(targetNode) ?: targetNode
        if (longClickable.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            waDeleteStage = 1
        }
        return false
    }

    private fun findLongClickableSelfOrAncestor(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = node
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isLongClickable && cur.isEnabled) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    private fun findClickableByTextOrDesc(node: AccessibilityNodeInfo?, target: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.trim().orEmpty()
        val d = node.contentDescription?.toString()?.trim().orEmpty()
        if (t.equals(target, ignoreCase = true) || d.equals(target, ignoreCase = true)) {
            findClickableSelfOrAncestor(node)?.let { return it }
        }
        for (i in 0 until node.childCount) {
            findClickableByTextOrDesc(node.getChild(i), target)?.let { return it }
        }
        return null
    }

    private fun findNodeContainingText(node: AccessibilityNodeInfo?, needle: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.trim().orEmpty()
        if (t.isNotEmpty() && t.contains(needle, ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            findNodeContainingText(node.getChild(i), needle)?.let { return it }
        }
        return null
    }

    private fun tryExecuteYouTubeChannelSub(): Boolean {
        val exp = pendingYtSubExpiresAtMs.get()
        if (exp == 0L) return true
        if (System.currentTimeMillis() > exp) {
            finishYtSubAttempt(YouTubeChannelSubResult.CHANNEL_NOT_FOUND_TIMEOUT)
            return true
        }
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg != "com.google.android.youtube") return false

        val wantSubscribe = pendingYtSubSubscribeMode
        val targetChannel = pendingYtSubChannelName

        if (wantSubscribe) {
            // Stage 2: Notification Bell bottom sheet open -> tap "All"
            if (ytSubStage == 2) {
                val allBtn = findClickableByTextOrDesc(root, "All")
                    ?: findClickableByTextOrDesc(root, "सभी")
                    ?: findNodeContainingText(root, "All")?.let { findClickableSelfOrAncestor(it) }
                if (allBtn != null && allBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    val res = if (ytSubWasAlreadySubscribed) {
                        YouTubeChannelSubResult.ALREADY_SUBSCRIBED_BELL_ALL
                    } else {
                        YouTubeChannelSubResult.SUBSCRIBED_BELL_ALL
                    }
                    finishYtSubAttempt(res)
                    return true
                }
                return false
            }

            // Stage 1: Subscribed -> tap "Subscribed" / Bell pill to open notification options
            if (ytSubStage == 1) {
                if (!pendingYtSubSetBellAll) {
                    finishYtSubAttempt(YouTubeChannelSubResult.SUBSCRIBED_BELL_SKIPPED)
                    return true
                }
                val bellBtn = findClickableByTextOrDesc(root, "Subscribed")
                    ?: findClickableByTextOrDesc(root, "सदस्यता ली गई")
                    ?: findNodeContainingDescKeyword(root, "notification")
                    ?: findNodeContainingDescKeyword(root, "Subscribed")
                if (bellBtn != null && bellBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    ytSubStage = 2
                    return false
                }
                return false
            }

            // Stage 0: Find "Subscribe" button (or "Subscribed" if already subscribed)
            val subBtn = findClickableByTextOrDesc(root, "Subscribe")
                ?: findClickableByTextOrDesc(root, "सदस्यता लें")
            if (subBtn != null && subBtn.isEnabled) {
                if (subBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    ytSubWasAlreadySubscribed = false
                    ytSubStage = 1
                    return false
                }
            }
            val alreadySub = findClickableByTextOrDesc(root, "Subscribed")
                ?: findClickableByTextOrDesc(root, "सदस्यता ली गई")
            if (alreadySub != null && alreadySub.isEnabled) {
                ytSubWasAlreadySubscribed = true
                if (pendingYtSubSetBellAll && alreadySub.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    ytSubStage = 2
                    return false
                }
                finishYtSubAttempt(YouTubeChannelSubResult.ALREADY_SUBSCRIBED_BELL_ALL)
                return true
            }

            // If still on search results, tap matching channel row once to open channel page
            if (targetChannel.isNotBlank() && !ytSubOpenedChannelPage) {
                val matchNode = findNodeContainingText(root, targetChannel)
                val clickable = findClickableSelfOrAncestor(matchNode)
                if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    ytSubOpenedChannelPage = true
                }
            }
            return false
        } else {
            // UNSUBSCRIBE FLOW
            // Stage 2: Confirm "Unsubscribe" dialog button
            if (ytSubStage == 2) {
                val confirmBtn = findClickableByTextOrDesc(root, "Unsubscribe")
                    ?: findClickableByTextOrDesc(root, "सदस्यता छोड़ें")
                    ?: findClickableByTextOrDesc(root, "OK")
                if (confirmBtn != null && confirmBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    finishYtSubAttempt(YouTubeChannelSubResult.UNSUBSCRIBED)
                    return true
                }
                return false
            }

            // Stage 1: Sheet open -> tap "Unsubscribe" menu row
            if (ytSubStage == 1) {
                val unsubOption = findClickableByTextOrDesc(root, "Unsubscribe")
                    ?: findClickableByTextOrDesc(root, "सदस्यता छोड़ें")
                if (unsubOption != null && unsubOption.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    ytSubStage = 2
                    return false
                }
                return false
            }

            // Stage 0: Find "Subscribed" pill and tap it
            val subscribedBtn = findClickableByTextOrDesc(root, "Subscribed")
                ?: findClickableByTextOrDesc(root, "सदस्यता ली गई")
            if (subscribedBtn != null && subscribedBtn.isEnabled) {
                if (subscribedBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    ytSubStage = 1
                    return false
                }
            }
            val notSubBtn = findClickableByTextOrDesc(root, "Subscribe")
                ?: findClickableByTextOrDesc(root, "सदस्यता लें")
            if (notSubBtn != null && ytSubOpenedChannelPage) {
                finishYtSubAttempt(YouTubeChannelSubResult.NOT_SUBSCRIBED)
                return true
            }
            if (targetChannel.isNotBlank() && !ytSubOpenedChannelPage) {
                val matchNode = findNodeContainingText(root, targetChannel)
                val clickable = findClickableSelfOrAncestor(matchNode)
                if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    ytSubOpenedChannelPage = true
                }
            }
            return false
        }
    }

    private fun findNodeContainingDescKeyword(node: AccessibilityNodeInfo?, keyword: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val d = node.contentDescription?.toString()?.trim().orEmpty()
        if (d.contains(keyword, ignoreCase = true)) {
            findClickableSelfOrAncestor(node)?.let { return it }
        }
        for (i in 0 until node.childCount) {
            findNodeContainingDescKeyword(node.getChild(i), keyword)?.let { return it }
        }
        return null
    }

    private fun findYouTubeRootWindow(): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active?.packageName?.toString() == "com.google.android.youtube") return active
        val wins = runCatching { windows }.getOrNull().orEmpty()
        for (w in wins) {
            val r = w.root ?: continue
            if (r.packageName?.toString() == "com.google.android.youtube") return r
        }
        return null
    }

    private fun tryClickFirstRealYouTubeVideo(): Boolean {
        val expiresAt = pendingYoutubeExpiresAtMs.get()
        if (expiresAt == 0L || System.currentTimeMillis() > expiresAt) return false

        val root = findYouTubeRootWindow() ?: return false

        val candidate = findBestRealYouTubeVideoNode(root, pendingYoutubeQuery) ?: return false
        val clickable = findClickableSelfOrAncestor(candidate) ?: candidate
        val title = extractCleanVideoTitle(candidate)

        if (pendingYoutubeExpiresAtMs.compareAndSet(expiresAt, 0L)) {
            mainHandler.removeCallbacks(youtubePoller)
            var clicked = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (!clicked) {
                val rect = android.graphics.Rect()
                clickable.getBoundsInScreen(rect)
                if (rect.width() > 20 && rect.height() > 20) {
                    clicked = ScreenVisionManager.tapByCoordinates(this, rect.centerX(), rect.centerY(), longPress = false)
                }
            }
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

    private fun findBestRealYouTubeVideoNode(root: AccessibilityNodeInfo, query: String): AccessibilityNodeInfo? {
        val tokens = query.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        var bestNode: AccessibilityNodeInfo? = null
        var bestScore = Int.MIN_VALUE

        fun dfs(node: AccessibilityNodeInfo?) {
            if (node == null) return
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val text = node.text?.toString()?.trim().orEmpty()
            val combined = "$desc $text".trim()
            if (combined.length >= 6) {
                val lower = combined.lowercase()
                val isBlocked = lower.contains("sponsored") ||
                    lower.contains("promoted") ||
                    lower.contains("shorts") ||
                    lower.contains("प्रायोजित") ||
                    lower.contains("विज्ञापन") ||
                    Regex("\\bad\\b").containsMatchIn(lower) ||
                    lower.startsWith("ad ") ||
                    lower.contains("· ad") ||
                    lower.contains("advertisement") ||
                    lower.startsWith("search youtube") ||
                    lower == "navigate up" ||
                    lower == "clear query"
                if (!isBlocked) {
                    val rect = android.graphics.Rect()
                    node.getBoundsInScreen(rect)
                    if (rect.top >= 150 && rect.width() >= 180 && rect.height() >= 60) {
                        var score = 0
                        if (isRealYouTubeVideoDescription(combined)) score += 60
                        if (lower.contains("play video")) score += 45
                        if (Regex("\\b\\d+:\\d{2}\\b").containsMatchIn(lower) || lower.contains("minute") || lower.contains("second")) score += 25
                        for (tok in tokens) {
                            if (lower.contains(tok)) score += 35
                        }
                        if (score >= 55 && score > bestScore) {
                            bestScore = score
                            bestNode = node
                        }
                    }
                }
            }
            for (i in 0 until node.childCount) {
                dfs(node.getChild(i))
            }
        }
        dfs(root)
        return bestNode ?: findFirstRealYouTubeVideoNode(root)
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
        faceGuardReceiver?.let { r -> runCatching { unregisterReceiver(r) } }
        faceGuardReceiver = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val WHATSAPP_POLL_INTERVAL_MS = 300L
        private const val YOUTUBE_POLL_INTERVAL_MS = 500L
        private val pendingWhatsAppExpiresAtMs = AtomicLong(0L)
        private val pendingYoutubeExpiresAtMs = AtomicLong(0L)
        @Volatile private var pendingYoutubeQuery: String = ""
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

        fun armYouTubeAutoPlay(windowMs: Long = 15_000L, query: String = ""): CompletableDeferred<String?> {
            finishYouTubeAttempt(null)
            val deferred = CompletableDeferred<String?>()
            youtubeResultDeferred = deferred
            pendingYoutubeQuery = query.trim()
            pendingYoutubeExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            instance?.let { svc ->
                svc.mainHandler.removeCallbacks(svc.youtubePoller)
                svc.mainHandler.postDelayed(svc.youtubePoller, YOUTUBE_POLL_INTERVAL_MS)
            }
            return deferred
        }

        private fun finishYouTubeAttempt(title: String?) {
            pendingYoutubeExpiresAtMs.set(0L)
            pendingYoutubeQuery = ""
            youtubeResultDeferred?.complete(title)
            youtubeResultDeferred = null
        }

        private val pendingPlayStoreExpiresAtMs = AtomicLong(0L)
        @Volatile private var pendingPlayStoreAppName: String = ""
        @Volatile private var playStoreOpenedResultCard: Boolean = false
        @Volatile private var playStoreDeferred: CompletableDeferred<PlayStoreInstallResult>? = null

        private val pendingUninstallExpiresAtMs = AtomicLong(0L)
        @Volatile private var uninstallDeferred: CompletableDeferred<Boolean>? = null

        private val pendingWaDeleteExpiresAtMs = AtomicLong(0L)
        @Volatile private var pendingWaDeleteText: String = ""
        @Volatile private var pendingWaDeleteForEveryone: Boolean = true
        @Volatile private var waDeleteStage: Int = 0
        @Volatile private var waDeleteDeferred: CompletableDeferred<WhatsAppDeleteResult>? = null

        fun armPlayStoreAutoInstall(appName: String, windowMs: Long = 18_000L): CompletableDeferred<PlayStoreInstallResult> {
            finishPlayStoreAttempt(PlayStoreInstallResult.BUTTON_NOT_FOUND_TIMEOUT)
            val deferred = CompletableDeferred<PlayStoreInstallResult>()
            val svc = instance
            if (svc == null) {
                deferred.complete(PlayStoreInstallResult.SERVICE_NOT_RUNNING)
                return deferred
            }
            pendingPlayStoreAppName = appName.trim()
            playStoreOpenedResultCard = false
            playStoreDeferred = deferred
            pendingPlayStoreExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            svc.mainHandler.removeCallbacks(svc.playStorePoller)
            svc.mainHandler.postDelayed(svc.playStorePoller, 500L)
            return deferred
        }

        private fun finishPlayStoreAttempt(res: PlayStoreInstallResult) {
            pendingPlayStoreExpiresAtMs.set(0L)
            pendingPlayStoreAppName = ""
            playStoreOpenedResultCard = false
            instance?.let { it.mainHandler.removeCallbacks(it.playStorePoller) }
            playStoreDeferred?.complete(res)
            playStoreDeferred = null
        }

        private val pendingSelfUpdateExpiresAtMs = AtomicLong(0L)

        fun armSelfUpdateAutoInstall(windowMs: Long = 15_000L): Boolean {
            val svc = instance ?: return false
            pendingSelfUpdateExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            svc.mainHandler.removeCallbacks(svc.selfUpdatePoller)
            svc.mainHandler.postDelayed(svc.selfUpdatePoller, 450L)
            return true
        }

        fun armUninstallAutoConfirm(windowMs: Long = 10_000L): CompletableDeferred<Boolean> {
            finishUninstallAttempt(false)
            val deferred = CompletableDeferred<Boolean>()
            val svc = instance
            if (svc == null) {
                deferred.complete(false)
                return deferred
            }
            uninstallDeferred = deferred
            pendingUninstallExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            svc.mainHandler.removeCallbacks(svc.uninstallPoller)
            svc.mainHandler.postDelayed(svc.uninstallPoller, 400L)
            return deferred
        }

        private fun finishUninstallAttempt(ok: Boolean) {
            pendingUninstallExpiresAtMs.set(0L)
            instance?.let { it.mainHandler.removeCallbacks(it.uninstallPoller) }
            uninstallDeferred?.complete(ok)
            uninstallDeferred = null
        }

        fun armWhatsAppDeleteMessage(
            targetText: String = "",
            deleteForEveryone: Boolean = true,
            windowMs: Long = 14_000L
        ): CompletableDeferred<WhatsAppDeleteResult> {
            finishWaDeleteAttempt(WhatsAppDeleteResult.MESSAGE_NOT_FOUND_TIMEOUT)
            val deferred = CompletableDeferred<WhatsAppDeleteResult>()
            val svc = instance
            if (svc == null) {
                deferred.complete(WhatsAppDeleteResult.SERVICE_NOT_RUNNING)
                return deferred
            }
            pendingWaDeleteText = targetText.trim()
            pendingWaDeleteForEveryone = deleteForEveryone
            waDeleteStage = 0
            waDeleteDeferred = deferred
            pendingWaDeleteExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            svc.mainHandler.removeCallbacks(svc.waDeletePoller)
            svc.mainHandler.postDelayed(svc.waDeletePoller, 500L)
            return deferred
        }

        private fun finishWaDeleteAttempt(res: WhatsAppDeleteResult) {
            pendingWaDeleteExpiresAtMs.set(0L)
            pendingWaDeleteText = ""
            waDeleteStage = 0
            instance?.let { it.mainHandler.removeCallbacks(it.waDeletePoller) }
            waDeleteDeferred?.complete(res)
            waDeleteDeferred = null
        }

        private val pendingYtSubExpiresAtMs = AtomicLong(0L)
        @Volatile private var pendingYtSubChannelName: String = ""
        @Volatile private var pendingYtSubSubscribeMode: Boolean = true
        @Volatile private var pendingYtSubSetBellAll: Boolean = true
        @Volatile private var ytSubStage: Int = 0
        @Volatile private var ytSubOpenedChannelPage: Boolean = false
        @Volatile private var ytSubWasAlreadySubscribed: Boolean = false
        @Volatile private var ytSubDeferred: CompletableDeferred<YouTubeChannelSubResult>? = null

        fun armYouTubeChannelSubscription(
            channelName: String,
            subscribe: Boolean = true,
            setBellAll: Boolean = true,
            windowMs: Long = 24_000L
        ): CompletableDeferred<YouTubeChannelSubResult> {
            finishYtSubAttempt(YouTubeChannelSubResult.CHANNEL_NOT_FOUND_TIMEOUT)
            val deferred = CompletableDeferred<YouTubeChannelSubResult>()
            val svc = instance
            if (svc == null) {
                deferred.complete(YouTubeChannelSubResult.SERVICE_NOT_RUNNING)
                return deferred
            }
            pendingYtSubChannelName = channelName.trim()
            pendingYtSubSubscribeMode = subscribe
            pendingYtSubSetBellAll = setBellAll
            ytSubStage = 0
            ytSubOpenedChannelPage = false
            ytSubWasAlreadySubscribed = false
            ytSubDeferred = deferred
            pendingYtSubExpiresAtMs.set(System.currentTimeMillis() + windowMs)
            svc.mainHandler.removeCallbacks(svc.ytSubPoller)
            svc.mainHandler.postDelayed(svc.ytSubPoller, 600L)
            return deferred
        }

        private fun finishYtSubAttempt(res: YouTubeChannelSubResult) {
            pendingYtSubExpiresAtMs.set(0L)
            pendingYtSubChannelName = ""
            ytSubStage = 0
            ytSubOpenedChannelPage = false
            ytSubWasAlreadySubscribed = false
            instance?.let { it.mainHandler.removeCallbacks(it.ytSubPoller) }
            ytSubDeferred?.complete(res)
            ytSubDeferred = null
        }

        enum class WhatsAppMicLockResult {
            LOCKED,
            SERVICE_NOT_RUNNING,
            NOT_IN_WHATSAPP,
            CALL_ERROR_POPUP,
            MIC_NOT_FOUND,
            GESTURE_CANCELLED,
            NOT_LOCKED
        }

        private fun nodeTreeContainsText(
            node: android.view.accessibility.AccessibilityNodeInfo?,
            predicate: (String) -> Boolean
        ): Boolean {
            if (node == null) return false
            val combined = "${node.text ?: ""} ${node.contentDescription ?: ""}".trim()
            if (combined.isNotEmpty() && predicate(combined)) return true
            for (i in 0 until node.childCount) {
                if (nodeTreeContainsText(node.getChild(i), predicate)) return true
            }
            return false
        }

        private fun findCallErrorDialogOkButton(
            root: android.view.accessibility.AccessibilityNodeInfo?
        ): android.view.accessibility.AccessibilityNodeInfo? {
            if (root == null) return null
            val byId = root.findAccessibilityNodeInfosByViewId("android:id/button1")
            if (!byId.isNullOrEmpty()) {
                val btn = byId.firstOrNull { it.isEnabled && it.isClickable }
                if (btn != null) return btn
            }
            val svc = instance ?: return null
            val okLabels = listOf("OK", "Ok", "ठीक है", "Got it", "Dismiss")
            for (lbl in okLabels) {
                val found = svc.findClickableByTextOrDesc(root, lbl)
                if (found != null && found.isEnabled) return found
            }
            return null
        }

        private fun findEditTextNode(
            node: android.view.accessibility.AccessibilityNodeInfo?
        ): android.view.accessibility.AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.className?.toString()?.contains("EditText", ignoreCase = true) == true && node.isEnabled) {
                return node
            }
            for (i in 0 until node.childCount) {
                findEditTextNode(node.getChild(i))?.let { return it }
            }
            return null
        }

        private fun findChatRowMatching(
            node: android.view.accessibility.AccessibilityNodeInfo?,
            recipientLower: String,
            svc: VenomAccessibilityService
        ): android.view.accessibility.AccessibilityNodeInfo? {
            if (node == null) return null
            val cls = node.className?.toString().orEmpty()
            if (!cls.contains("EditText", ignoreCase = true)) {
                val txt = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if ((txt.isNotEmpty() && txt.lowercase().contains(recipientLower)) ||
                    (desc.isNotEmpty() && desc.lowercase().contains(recipientLower))
                ) {
                    val clickable = svc.findClickableSelfOrAncestor(node)
                    if (clickable != null && clickable.isEnabled) {
                        val rect = android.graphics.Rect()
                        clickable.getBoundsInScreen(rect)
                        // Skip top search bar area rows if possible
                        if (rect.top > 120 && !rect.isEmpty) return clickable
                    }
                }
            }
            for (i in 0 until node.childCount) {
                findChatRowMatching(node.getChild(i), recipientLower, svc)?.let { return it }
            }
            return null
        }

        /**
         * Detects and clicks OK on WhatsApp's "Can't record voice messages during a phone call."
         * dialog, waits ~450ms, and re-fetches rootInActiveWindow (retries up to maxAttempts).
         * Returns true if no call-error dialog remains visible.
         */
        suspend fun dismissWhatsAppCallErrorDialog(maxAttempts: Int = 2): Boolean {
            val svc = instance ?: return false
            val attempts = maxAttempts.coerceAtLeast(1)
            repeat(attempts) {
                val root = svc.rootInActiveWindow ?: return false
                val hasPopup = nodeTreeContainsText(root) { text ->
                    WhatsAppVoiceNoteEngine.isCallErrorDialogText(text)
                }
                if (!hasPopup) return true
                val okBtn = findCallErrorDialogOkButton(root)
                if (okBtn != null) {
                    runCatching {
                        okBtn.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    }
                }
                delay(450L)
            }
            val finalRoot = svc.rootInActiveWindow ?: return false
            return !nodeTreeContainsText(finalRoot) { text ->
                WhatsAppVoiceNoteEngine.isCallErrorDialogText(text)
            }
        }

        /**
         * Returns true if WhatsApp/W4B is currently open inside a chat screen (matching recipient
         * when non-blank, checking conversation header title or last-10 phone digits).
         */
        fun isWhatsAppChatOpenFor(recipient: String): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return false
            val inChatComposer = findWhatsAppVoiceMicNode(root) != null || svc.findWhatsAppEntryBox(root, pkg) != null
            if (!inChatComposer) return false
            val needle = recipient.trim()
            if (needle.isEmpty()) return true
            val needleLower = needle.lowercase()
            val needleDigits = needle.filter { it.isDigit() }
            val last10 = if (needleDigits.length >= 7) needleDigits.takeLast(10) else ""
            val headerNodes = root.findAccessibilityNodeInfosByViewId("$pkg:id/conversation_contact_name")
            if (!headerNodes.isNullOrEmpty()) {
                return headerNodes.any { node ->
                    val title = node.text?.toString()?.trim().orEmpty()
                    val titleDigits = title.filter { it.isDigit() }
                    title.lowercase().contains(needleLower) ||
                        (last10.isNotEmpty() && titleDigits.endsWith(last10))
                }
            }
            val screenHeight = svc.resources.displayMetrics.heightPixels
            return nodeTreeContainsInTopBar(root, (screenHeight * 0.22f).toInt()) { text ->
                val lower = text.lowercase()
                val digits = text.filter { it.isDigit() }
                lower.contains(needleLower) || (last10.isNotEmpty() && digits.endsWith(last10))
            }
        }

        private fun nodeTreeContainsInTopBar(
            node: android.view.accessibility.AccessibilityNodeInfo?,
            maxBottomPx: Int,
            predicate: (String) -> Boolean
        ): Boolean {
            if (node == null) return false
            val rect = android.graphics.Rect()
            node.getBoundsInScreen(rect)
            if (rect.top <= maxBottomPx) {
                val combined = "${node.text ?: ""} ${node.contentDescription ?: ""}".trim()
                if (combined.isNotEmpty() && predicate(combined)) return true
            }
            for (i in 0 until node.childCount) {
                if (nodeTreeContainsInTopBar(node.getChild(i), maxBottomPx, predicate)) return true
            }
            return false
        }

        /**
         * Fallback when direct wa.me deep-link could not open the contact chat: uses WhatsApp's
         * in-app search bar via Accessibility to open the recipient chat and waits for composer/mic.
         */
        suspend fun searchAndOpenWhatsAppChat(recipient: String, timeoutMs: Long = 6_000L): Boolean {
            val svc = instance ?: return false
            val needle = recipient.trim()
            if (needle.isEmpty()) return false
            val deadline = System.currentTimeMillis() + timeoutMs
            var searchTapped = false
            var textEntered = false
            var rowClicked = false
            while (System.currentTimeMillis() < deadline) {
                val root = svc.rootInActiveWindow
                val pkg = root?.packageName?.toString().orEmpty()
                if (root == null || (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b")) {
                    delay(300L)
                    continue
                }
                dismissWhatsAppCallErrorDialog(maxAttempts = 1)
                if (isWhatsAppChatOpenFor(needle)) return true
                if (rowClicked) {
                    val fresh = svc.rootInActiveWindow
                    if (fresh != null && findWhatsAppVoiceMicNode(fresh) != null) return true
                    delay(300L)
                    continue
                }
                if (!searchTapped) {
                    val searchById = root.findAccessibilityNodeInfosByViewId("$pkg:id/menuitem_search")
                        ?.firstOrNull { it.isEnabled }
                        ?.let { svc.findClickableSelfOrAncestor(it) }
                    val searchBtn = searchById
                        ?: svc.findClickableByContentDescription(root, "Search")
                        ?: svc.findClickableByTextOrDesc(root, "Search")
                        ?: svc.findClickableByTextOrDesc(root, "खोजें")
                    if (searchBtn != null) {
                        searchTapped = runCatching {
                            searchBtn.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                        }.getOrDefault(false)
                        delay(400L)
                        continue
                    }
                }
                if (!textEntered) {
                    val editNode = root.findAccessibilityNodeInfosByViewId("$pkg:id/search_src_text")
                        ?.firstOrNull { it.isEnabled }
                        ?: findEditTextNode(root)
                    if (editNode != null) {
                        val bundle = Bundle().apply {
                            putCharSequence(
                                android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                needle
                            )
                        }
                        textEntered = runCatching {
                            editNode.performAction(
                                android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,
                                bundle
                            )
                        }.getOrDefault(false)
                        delay(700L)
                        continue
                    }
                }
                if (textEntered) {
                    val row = findChatRowMatching(root, needle.lowercase(), svc)
                    if (row != null) {
                        rowClicked = runCatching {
                            row.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                        }.getOrDefault(false)
                        delay(500L)
                        continue
                    }
                }
                delay(300L)
            }
            return isWhatsAppChatOpenFor(needle)
        }

        fun findWhatsAppVoiceMicNode(root: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
            if (root == null) return null
            val svc = instance ?: return null
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
                val idNodes = root.findAccessibilityNodeInfosByViewId("$pkg:id/voice_note_btn")
                if (!idNodes.isNullOrEmpty()) {
                    val candidate = idNodes.firstOrNull { n ->
                        val r = android.graphics.Rect()
                        n.getBoundsInScreen(r)
                        n.isEnabled && !r.isEmpty
                    }
                    if (candidate != null) return candidate
                }
            }
            val minBottomY = (svc.resources.displayMetrics.heightPixels * 0.60f).toInt()
            return findBottomVoiceMicNode(root, minBottomY, svc) ?: findAnyVoiceMicNode(root, svc)
        }

        private fun findBottomVoiceMicNode(
            node: android.view.accessibility.AccessibilityNodeInfo?,
            minBottomY: Int,
            svc: VenomAccessibilityService
        ): android.view.accessibility.AccessibilityNodeInfo? {
            if (node == null) return null
            if (svc.isVoiceMicNode(node)) {
                val rect = android.graphics.Rect()
                node.getBoundsInScreen(rect)
                if (!rect.isEmpty && rect.bottom >= minBottomY) return node
            }
            for (i in 0 until node.childCount) {
                findBottomVoiceMicNode(node.getChild(i), minBottomY, svc)?.let { return it }
            }
            return null
        }

        private fun findAnyVoiceMicNode(
            node: android.view.accessibility.AccessibilityNodeInfo?,
            svc: VenomAccessibilityService
        ): android.view.accessibility.AccessibilityNodeInfo? {
            if (node == null) return null
            if (svc.isVoiceMicNode(node)) return node
            for (i in 0 until node.childCount) {
                findAnyVoiceMicNode(node.getChild(i), svc)?.let { return it }
            }
            return null
        }

        /**
         * Checks whether WhatsApp has genuinely entered locked voice-recording mode
         * (Send / Trash / Cancel / Pause / recording timer node visible).
         */
        fun isWhatsAppRecordingLocked(
            root: android.view.accessibility.AccessibilityNodeInfo?,
            pkg: String
        ): Boolean {
            if (root == null) return false
            val svc = instance ?: return false
            val lockIds = listOf(
                "$pkg:id/voice_note_btn_send",
                "$pkg:id/voice_note_cancel",
                "$pkg:id/voice_note_btn_trash",
                "$pkg:id/recording_timer",
                "$pkg:id/delete_btn",
                "$pkg:id/pause_btn",
                "$pkg:id/send_voice_note"
            )
            for (id in lockIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                if (!nodes.isNullOrEmpty() && nodes.any { it.isVisibleToUser }) return true
            }
            val entry = svc.findWhatsAppEntryBox(root, pkg)
            val hasTextDraft = entry != null && !svc.isEntryEmptyOrHint(entry)
            if (!hasTextDraft && findWhatsAppVoiceMicNode(root) == null && svc.findWhatsAppSendButton(root, pkg) != null) {
                return true
            }
            val lockKeywords = listOf(
                "send voice message", "pause recording", "delete recording",
                "discard", "cancel recording", "हटाएं"
            )
            if (nodeTreeContainsText(root) { text ->
                    val lower = text.lowercase()
                    lockKeywords.any { lower.contains(it) }
                }
            ) {
                return true
            }
            val timerRegex = Regex("^0:\\d{2}$")
            return nodeTreeContainsText(root) { text -> timerRegex.matches(text.trim()) }
        }

        private suspend fun dispatchGestureAndAwait(
            svc: VenomAccessibilityService,
            gesture: android.accessibilityservice.GestureDescription
        ): Boolean = suspendCancellableCoroutine { cont ->
            val dispatched = runCatching {
                svc.dispatchGesture(
                    gesture,
                    object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    svc.mainHandler
                )
            }.getOrDefault(false)
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }

        /**
         * Hardened hold-and-lock flow:
         * 1) Dismisses any "Can't record voice messages during a phone call." dialog (retry 2x, 450ms wait).
         * 2) Computes density-aware swipe distance: (heightPixels * 0.14f).coerceIn(180f, 380f).
         * 3) Awaits dispatchGesture callback via suspendCancellableCoroutine.
         * 4) Verifies WhatsApp actually entered recording/locked state before returning LOCKED.
         */
        suspend fun performHoldAndLockWhatsAppMicVerified(): WhatsAppMicLockResult {
            val svc = instance ?: return WhatsAppMicLockResult.SERVICE_NOT_RUNNING
            val popupCleared = dismissWhatsAppCallErrorDialog(maxAttempts = 2)
            if (!popupCleared) return WhatsAppMicLockResult.CALL_ERROR_POPUP

            var retriedAfterPopup = false
            while (true) {
                val root = svc.rootInActiveWindow ?: return WhatsAppMicLockResult.NOT_IN_WHATSAPP
                val pkg = root.packageName?.toString().orEmpty()
                if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") {
                    return WhatsAppMicLockResult.NOT_IN_WHATSAPP
                }
                if (isWhatsAppRecordingLocked(root, pkg)) {
                    return WhatsAppMicLockResult.LOCKED
                }
                val mic = findWhatsAppVoiceMicNode(root) ?: return WhatsAppMicLockResult.MIC_NOT_FOUND
                val rect = android.graphics.Rect()
                mic.getBoundsInScreen(rect)
                if (rect.isEmpty) return WhatsAppMicLockResult.MIC_NOT_FOUND

                val metrics = svc.resources.displayMetrics
                val swipeDist = WhatsAppVoiceNoteEngine.computeMicLockSwipeDistancePx(metrics.heightPixels)
                val startX = rect.exactCenterX()
                val startY = rect.exactCenterY()
                val lockY = (startY - swipeDist).coerceAtLeast(80f)

                val gesture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val holdPath = android.graphics.Path().apply {
                        moveTo(startX, startY)
                        lineTo(startX, startY - 2f)
                    }
                    val holdStroke = android.accessibilityservice.GestureDescription.StrokeDescription(
                        holdPath,
                        0L,
                        280L,
                        true
                    )
                    val swipePath = android.graphics.Path().apply {
                        moveTo(startX, startY - 2f)
                        lineTo(startX, lockY)
                    }
                    val swipeStroke = holdStroke.continueStroke(swipePath, 0L, 420L, false)
                    android.accessibilityservice.GestureDescription.Builder()
                        .addStroke(swipeStroke)
                        .build()
                } else {
                    val path = android.graphics.Path().apply {
                        moveTo(startX, startY)
                        lineTo(startX, lockY)
                    }
                    android.accessibilityservice.GestureDescription.Builder()
                        .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 700L))
                        .build()
                }

                val gestureOk = dispatchGestureAndAwait(svc, gesture)
                if (!gestureOk) {
                    return WhatsAppMicLockResult.GESTURE_CANCELLED
                }

                var sawPopup = false
                val verifyDeadline = System.currentTimeMillis() + 1_600L
                while (System.currentTimeMillis() < verifyDeadline) {
                    delay(200L)
                    val fresh = svc.rootInActiveWindow ?: continue
                    val freshPkg = fresh.packageName?.toString().orEmpty()
                    if (nodeTreeContainsText(fresh) { WhatsAppVoiceNoteEngine.isCallErrorDialogText(it) }) {
                        sawPopup = true
                        break
                    }
                    if ((freshPkg == "com.whatsapp" || freshPkg == "com.whatsapp.w4b") &&
                        isWhatsAppRecordingLocked(fresh, freshPkg)
                    ) {
                        return WhatsAppMicLockResult.LOCKED
                    }
                }

                if (sawPopup) {
                    val cleared = dismissWhatsAppCallErrorDialog(maxAttempts = 2)
                    if (!cleared || retriedAfterPopup) {
                        return WhatsAppMicLockResult.CALL_ERROR_POPUP
                    }
                    retriedAfterPopup = true
                    continue
                }

                // Clean up any partial recording state before reporting failure
                tapWhatsAppVoiceTrash()
                return WhatsAppMicLockResult.NOT_LOCKED
            }
        }

        fun performHoldAndLockWhatsAppMic(): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return false
            val mic = findWhatsAppVoiceMicNode(root) ?: return false
            val rect = android.graphics.Rect()
            mic.getBoundsInScreen(rect)
            if (rect.isEmpty) return false
            val swipeDist = WhatsAppVoiceNoteEngine.computeMicLockSwipeDistancePx(
                svc.resources.displayMetrics.heightPixels
            )
            val startX = rect.exactCenterX()
            val startY = rect.exactCenterY()
            val lockY = (startY - swipeDist).coerceAtLeast(80f)
            val path = android.graphics.Path().apply {
                moveTo(startX, startY)
                lineTo(startX, lockY)
            }
            val gesture = android.accessibilityservice.GestureDescription.Builder()
                .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 650L))
                .build()
            return runCatching { svc.dispatchGesture(gesture, null, null) }.getOrDefault(false)
        }

        suspend fun tapWhatsAppVoiceSendVerified(maxAttempts: Int = 4): Boolean {
            repeat(maxAttempts.coerceAtLeast(1)) {
                val svc = instance ?: return false
                val root = svc.rootInActiveWindow
                val pkg = root?.packageName?.toString().orEmpty()
                if (root != null && (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b")) {
                    val voiceSendIds = listOf(
                        "$pkg:id/voice_note_btn_send",
                        "$pkg:id/send_voice_note",
                        "$pkg:id/send",
                        "$pkg:id/send_container"
                    )
                    for (id in voiceSendIds) {
                        val nodes = root.findAccessibilityNodeInfosByViewId(id)
                        if (!nodes.isNullOrEmpty()) {
                            for (n in nodes) {
                                if (svc.isVoiceMicNode(n)) continue
                                val clickable = svc.findClickableSelfOrAncestor(n)
                                if (clickable != null && !svc.isVoiceMicNode(clickable)) {
                                    if (runCatching {
                                            clickable.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                                        }.getOrDefault(false)
                                    ) {
                                        return true
                                    }
                                }
                            }
                        }
                    }
                    val sendLabels = listOf("Send voice message", "Send", "भेजें", "Send message", "Send button")
                    for (lbl in sendLabels) {
                        val found = svc.findClickableByContentDescription(root, lbl)
                            ?: svc.findClickableByTextOrDesc(root, lbl)
                        if (found != null && found.isEnabled && !svc.isVoiceMicNode(found)) {
                            if (runCatching {
                                    found.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                                }.getOrDefault(false)
                            ) {
                                return true
                            }
                        }
                    }
                }
                delay(250L)
            }
            return false
        }

        fun tapWhatsAppVoiceSend(): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return false
            val sendBtn = svc.findWhatsAppSendButton(root, pkg) ?: return false
            return runCatching { sendBtn.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        }

        fun tapWhatsAppVoiceTrash(): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
                val trashIds = listOf(
                    "$pkg:id/voice_note_cancel",
                    "$pkg:id/voice_note_btn_trash",
                    "$pkg:id/delete_btn",
                    "$pkg:id/delete"
                )
                for (id in trashIds) {
                    val nodes = root.findAccessibilityNodeInfosByViewId(id)
                    if (!nodes.isNullOrEmpty()) {
                        for (n in nodes) {
                            val clickable = svc.findClickableSelfOrAncestor(n) ?: n
                            if (runCatching {
                                    clickable.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                                }.getOrDefault(false)
                            ) {
                                return true
                            }
                        }
                    }
                }
            }
            val labels = listOf("Delete", "Cancel", "Trash", "Discard", "हटाएं", "रद्द")
            for (label in labels) {
                val found = svc.findClickableByContentDescription(root, label)
                    ?: svc.findClickableByTextOrDesc(root, label)
                if (found != null) {
                    return runCatching { found.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                }
            }
            return false
        }

                fun isRunning(): Boolean = instance != null

        fun getCurrentForegroundPackage(): String =
            runCatching { instance?.rootInActiveWindow?.packageName?.toString().orEmpty() }.getOrDefault("")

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
            val hasClearTask = (intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK) != 0
            if (hasClearTask) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            return try {
                // Active AccessibilityService is BAL-exempt on Android 10-15 and throws synchronously
                // on ActivityNotFoundException / SecurityException (unlike PendingIntent.send).
                svc.startActivity(intent)
                true
            } catch (e: android.content.ActivityNotFoundException) {
                false
            } catch (e: SecurityException) {
                false
            } catch (_: Exception) {
                try {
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
                        true
                    } else {
                        false
                    }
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
        @Volatile
        var lastScreenshotError: String? = null
            private set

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
            if (com.venomai.free.automation.ScreenVisionPrivacyGuard.isScreenVisionBlocked()) return ""
            val svc = instance ?: return "Venom Accessibility Service is not running."
            return ScreenVisionManager.captureScreenSummary(svc, maxElements)
        }

        suspend fun captureScreenJpegFast(maxDim: Int = 1080, quality: Int = 82): ByteArray? {
            if (com.venomai.free.automation.ScreenVisionPrivacyGuard.isScreenVisionBlocked()) {
                lastScreenshotError = com.venomai.free.automation.ScreenVisionPrivacyGuard.blockReasonMessage()
                return null
            }
            val svc = instance ?: run {
                lastScreenshotError = "Venom Accessibility Service is not running."
                return null
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                lastScreenshotError = "Screen screenshot capture requires Android 11 (API 30) or higher."
                return null
            }
            val now = System.currentTimeMillis()
            val cached = lastScreenshotJpeg
            if (cached != null && (now - lastScreenshotAtMs) < 700L) {
                lastScreenshotError = null
                return cached
            }
            val firstAttempt = takeScreenshotAttempt(svc, maxDim, quality)
            if (firstAttempt.bytes != null) {
                lastScreenshotError = null
                return firstAttempt.bytes
            }
            if (ScreenCaptureErrorHelper.shouldRetryScreenshotError(firstAttempt.errorCode)) {
                kotlinx.coroutines.delay(450L)
                val retryAttempt = takeScreenshotAttempt(svc, maxDim, quality)
                if (retryAttempt.bytes != null) {
                    lastScreenshotError = null
                    return retryAttempt.bytes
                }
                val recentCached = lastScreenshotJpeg
                if (recentCached != null && (System.currentTimeMillis() - lastScreenshotAtMs) < 4_000L) {
                    android.util.Log.w("VenomAccessibility", "Screenshot rate-limited after retry; reusing recent cached frame")
                    lastScreenshotError = null
                    return recentCached
                }
                lastScreenshotError = retryAttempt.errorMessage
                return null
            }
            lastScreenshotError = firstAttempt.errorMessage
            return null
        }

        private data class ScreenshotAttempt(
            val bytes: ByteArray? = null,
            val errorCode: Int = 0,
            val errorMessage: String? = null
        )

        private suspend fun takeScreenshotAttempt(
            svc: AccessibilityService,
            maxDim: Int,
            quality: Int
        ): ScreenshotAttempt {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return ScreenshotAttempt(errorMessage = "Screen screenshot capture requires Android 11 (API 30) or higher.")
            }
            val deferred = CompletableDeferred<ScreenshotAttempt>()
            return try {
                svc.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    svc.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            var hwBitmap: Bitmap? = null
                            var swBitmap: Bitmap? = null
                            var scaled: Bitmap? = null
                            val buffer = screenshot.hardwareBuffer
                            try {
                                val colorSpace = screenshot.colorSpace
                                hwBitmap = Bitmap.wrapHardwareBuffer(buffer, colorSpace)
                                if (hwBitmap == null) {
                                    val msg = "wrapHardwareBuffer returned null"
                                    android.util.Log.w("VenomAccessibility", "captureScreenJpegFast failed: $msg")
                                    deferred.complete(ScreenshotAttempt(errorMessage = msg))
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
                                val clampedQ = quality.coerceIn(50, 95)
                                val out = ByteArrayOutputStream(64 * 1024)
                                target.compress(Bitmap.CompressFormat.JPEG, clampedQ, out)
                                var bytes = out.toByteArray()
                                if (bytes.size > ScreenCaptureErrorHelper.MAX_WEBSOCKET_JPEG_BYTES && clampedQ > 52) {
                                    out.reset()
                                    target.compress(Bitmap.CompressFormat.JPEG, 52, out)
                                    bytes = out.toByteArray()
                                }
                                lastScreenshotAtMs = System.currentTimeMillis()
                                lastScreenshotJpeg = bytes
                                deferred.complete(ScreenshotAttempt(bytes = bytes))
                            } catch (t: Throwable) {
                                val msg = "Screenshot decode/compress failed: ${t.javaClass.simpleName}: ${t.message}"
                                android.util.Log.w("VenomAccessibility", msg, t)
                                deferred.complete(ScreenshotAttempt(errorMessage = msg))
                            } finally {
                                runCatching { buffer.close() }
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
                            val msg = ScreenCaptureErrorHelper.describeScreenshotError(errorCode)
                            android.util.Log.w("VenomAccessibility", "takeScreenshot onFailure: $msg")
                            deferred.complete(ScreenshotAttempt(errorCode = errorCode, errorMessage = msg))
                        }
                    }
                )
                withTimeoutOrNull(2400L) { deferred.await() } ?: run {
                    val msg = "Screenshot capture timed out after 2400ms"
                    android.util.Log.w("VenomAccessibility", msg)
                    ScreenshotAttempt(errorMessage = msg)
                }
            } catch (t: Throwable) {
                val msg = "takeScreenshot threw ${t.javaClass.simpleName}: ${t.message}"
                android.util.Log.w("VenomAccessibility", msg, t)
                ScreenshotAttempt(errorMessage = msg)
            }
        }

        suspend fun resolvePendingVoiceConfirmation(transcript: String): ScreenActionOutcome? {
            val svc = instance ?: return null
            val decision = AccessibilityControlPolicy.classifyVoiceConfirmation(transcript)
            if (decision == VoiceConfirmationDecision.NONE) return null
            val pending = HumanAccessibilityControlStore.consumePendingAction() ?: return null
            return if (decision == VoiceConfirmationDecision.CONFIRM) {
                HumanAccessibilityControlStore.recordEvent(
                    svc,
                    SafetyEventLogEntry(
                        timestampMs = System.currentTimeMillis(),
                        action = pending.action,
                        targetLabel = pending.targetLabel.orEmpty(),
                        packageName = pending.packageName,
                        decision = "CONFIRMED",
                        categoryId = pending.category?.id,
                        reason = "Approved by voice confirmation"
                    )
                )
                executeScreenActionUnchecked(
                    svc = svc,
                    action = pending.action,
                    targetLabel = pending.targetLabel,
                    text = pending.text,
                    direction = pending.direction,
                    count = pending.count,
                    x = pending.x,
                    y = pending.y,
                    speedMode = HumanAccessibilityControlStore.getConfig(svc).speedMode
                )
            } else {
                HumanAccessibilityControlStore.recordEvent(
                    svc,
                    SafetyEventLogEntry(
                        timestampMs = System.currentTimeMillis(),
                        action = pending.action,
                        targetLabel = pending.targetLabel.orEmpty(),
                        packageName = pending.packageName,
                        decision = "CANCELLED",
                        categoryId = pending.category?.id,
                        reason = "Cancelled by voice command"
                    )
                )
                ScreenActionOutcome(
                    success = false,
                    message = "Cancelled protected action '${pending.targetLabel ?: pending.action}'.",
                    chatNotice = "Action cancelled"
                )
            }
        }

        private suspend fun executeScreenActionUnchecked(
            svc: VenomAccessibilityService,
            action: String,
            targetLabel: String?,
            text: String,
            direction: String,
            count: Int,
            x: Int?,
            y: Int?,
            speedMode: com.venomai.free.automation.GestureSpeedMode
        ): ScreenActionOutcome {
            return when (action.trim().lowercase()) {
                "tap", "click" -> when {
                    !targetLabel.isNullOrBlank() -> ScreenVisionManager.tapElementByLabelDetailed(svc, targetLabel, longPress = false)
                    x != null && y != null -> {
                        val ok = ScreenVisionManager.tapByCoordinatesSuspend(svc, x, y, longPress = false, speedMode = speedMode)
                        ScreenActionOutcome(ok, if (ok) "Tapped coordinates ($x, $y)." else "Coordinate tap failed at ($x, $y).", if (ok) "Tapped ($x,$y)" else "Tap failed")
                    }
                    else -> ScreenActionOutcome(false, "Provide target_label (or #index) or x,y coordinates to tap.", "Missing tap target")
                }
                "long_press", "long_click" -> when {
                    !targetLabel.isNullOrBlank() -> ScreenVisionManager.tapElementByLabelDetailed(svc, targetLabel, longPress = true)
                    x != null && y != null -> {
                        val ok = ScreenVisionManager.tapByCoordinatesSuspend(svc, x, y, longPress = true, speedMode = speedMode)
                        ScreenActionOutcome(ok, if (ok) "Long-pressed ($x, $y)." else "Long-press failed at ($x, $y).", if (ok) "Long-pressed" else "Long-press failed")
                    }
                    else -> ScreenActionOutcome(false, "Provide target_label or x,y coordinates to long-press.", "Missing target")
                }
                "type", "input", "set_text" -> {
                    val ok = ScreenVisionManager.typeTextIntoTarget(svc, targetLabel, text)
                    ScreenActionOutcome(ok, if (ok) "Typed text into target input." else "Could not find editable input field on screen.", if (ok) "Typed text" else "Type failed")
                }
                "scroll", "swipe" -> ScreenVisionManager.scrollDirectionSuspend(svc, direction, count, speedMode = speedMode)
                "scroll_and_tap", "find_and_tap" -> ScreenVisionManager.scrollAndTapSuspend(
                    svc,
                    targetLabel.orEmpty(),
                    direction,
                    maxScrolls = count.coerceIn(3, speedMode.maxScrollRetries.coerceAtLeast(3))
                )
                "back", "home", "recents", "overview" -> {
                    val ok = ScreenVisionManager.performGlobalNavigation(svc, action)
                    ScreenActionOutcome(ok, if (ok) "Performed '$action'." else "Failed to perform '$action'.", "Nav: $action")
                }
                else -> ScreenActionOutcome(false, "Unsupported screen action '$action'.", "Unknown action")
            }
        }

        suspend fun performScreenActionDetailed(
            action: String,
            targetLabel: String? = null,
            text: String = "",
            direction: String = "down",
            count: Int = 1,
            x: Int? = null,
            y: Int? = null
        ): ScreenActionOutcome {
            val svc = instance ?: return ScreenActionOutcome(
                success = false,
                message = "Venom Accessibility Service is not running.",
                chatNotice = "Enable Accessibility"
            )
            val cfg = HumanAccessibilityControlStore.getConfig(svc)
            val activePkg = runCatching { svc.rootInActiveWindow?.packageName?.toString().orEmpty() }.getOrDefault("")
            val isFocusedPassword = runCatching {
                val root = svc.rootInActiveWindow
                val focused = root?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                focused?.isPassword == true
            }.getOrDefault(false)

            val verdict = AccessibilityControlPolicy.evaluateActionSafety(
                config = cfg,
                action = action,
                targetLabel = targetLabel,
                text = text,
                packageName = activePkg,
                isPassword = isFocusedPassword && action.trim().lowercase() in setOf("type", "input", "set_text")
            )

            when (verdict.decision) {
                SafetyDecision.BLOCK -> {
                    HumanAccessibilityControlStore.recordEvent(
                        svc,
                        SafetyEventLogEntry(
                            timestampMs = System.currentTimeMillis(),
                            action = action,
                            targetLabel = targetLabel.orEmpty(),
                            packageName = activePkg,
                            decision = "BLOCK",
                            categoryId = verdict.category?.id,
                            reason = verdict.reason
                        )
                    )
                    return ScreenActionOutcome(
                        success = false,
                        message = verdict.reason,
                        chatNotice = "Blocked: ${verdict.category?.title ?: "Safety"}"
                    )
                }
                SafetyDecision.NEEDS_VOICE_CONFIRMATION -> {
                    val now = System.currentTimeMillis()
                    HumanAccessibilityControlStore.setPendingAction(
                        PendingSafetyAction(
                            action = action,
                            targetLabel = targetLabel,
                            text = text,
                            direction = direction,
                            count = count,
                            x = x,
                            y = y,
                            packageName = activePkg,
                            category = verdict.category,
                            reason = verdict.reason,
                            createdAtMs = now,
                            expiresAtMs = now + cfg.confirmationTimeoutMs
                        )
                    )
                    HumanAccessibilityControlStore.recordEvent(
                        svc,
                        SafetyEventLogEntry(
                            timestampMs = now,
                            action = action,
                            targetLabel = targetLabel.orEmpty(),
                            packageName = activePkg,
                            decision = "ASK",
                            categoryId = verdict.category?.id,
                            reason = verdict.reason
                        )
                    )
                    return ScreenActionOutcome(
                        success = false,
                        message = "${verdict.voicePrompt} Say Confirm or Cancel / Ruko.",
                        chatNotice = "Confirm: ${verdict.category?.title ?: "Protected"}"
                    )
                }
                SafetyDecision.ALLOW -> Unit
            }

            return executeScreenActionUnchecked(
                svc = svc,
                action = action,
                targetLabel = targetLabel,
                text = text,
                direction = direction,
                count = count,
                x = x,
                y = y,
                speedMode = cfg.speedMode
            )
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
