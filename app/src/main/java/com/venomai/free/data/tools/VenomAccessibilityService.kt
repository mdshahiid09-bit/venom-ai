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

        // 3. Passive non-blocking Smart Yield detection + click verification timestamp
        when (event?.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                lastViewClickedAtMs.set(now)
                com.venomai.free.cursor.LiveCursorOverlayController.onPassiveUserInteraction(this)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START -> {
                com.venomai.free.cursor.LiveCursorOverlayController.onPassiveUserInteraction(this)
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

        // --- Live Visual AI Cursor V2 additive-only helpers ---

        fun isActiveWindowPasswordOrSecure(): Boolean {
            val svc = instance ?: return false
            return runCatching {
                val root = svc.rootInActiveWindow ?: return@runCatching false
                val focused = root.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                val isPwd = focused?.isPassword == true
                if (isPwd) return@runCatching true
                false
            }.getOrDefault(false)
        }

        fun snapshotUiNodesForCursor(maxNodes: Int = 220): List<com.venomai.free.cursor.CursorUiNodeInfo> {
            val svc = instance ?: return emptyList()
            val root = runCatching { svc.rootInActiveWindow }.getOrNull() ?: return emptyList()
            val rootRect = android.graphics.Rect()
            runCatching { root.getBoundsInScreen(rootRect) }
            val rootArea = (rootRect.width().coerceAtLeast(1) * rootRect.height().coerceAtLeast(1))

            val out = mutableListOf<com.venomai.free.cursor.CursorUiNodeInfo>()
            val queue = ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
            queue.add(root)
            val rect = android.graphics.Rect()
            val ancRect = android.graphics.Rect()
            val siblingRect = android.graphics.Rect()
            while (queue.isNotEmpty() && out.size < maxNodes) {
                val node = queue.removeFirst()
                runCatching {
                    for (i in 0 until node.childCount) {
                        node.getChild(i)?.let { queue.add(it) }
                    }
                    if (!node.isVisibleToUser) return@runCatching
                    node.getBoundsInScreen(rect)
                    if (rect.width() <= 0 || rect.height() <= 0) return@runCatching

                    val txt = node.text?.toString().orEmpty().trim()
                    val desc = node.contentDescription?.toString().orEmpty().trim()
                    val viewId = node.viewIdResourceName.orEmpty().trim()
                    val cls = node.className?.toString().orEmpty()
                    if (txt.isEmpty() && desc.isEmpty() && viewId.isEmpty() && !node.isClickable && !node.isEditable) {
                        return@runCatching
                    }

                    // Climb up to 4 parent levels to find the nearest real clickable container (skip full-root container)
                    var targetBounds = android.graphics.Rect(rect)
                    var effectiveClickable = node.isClickable
                    if (!effectiveClickable) {
                        var parent = node.parent
                        var depth = 0
                        while (parent != null && depth < 4) {
                            if (parent.isClickable && parent.isVisibleToUser) {
                                parent.getBoundsInScreen(ancRect)
                                val ancArea = ancRect.width().coerceAtLeast(0) * ancRect.height().coerceAtLeast(0)
                                if (ancArea in 1..(rootArea * 3 / 4)) {
                                    targetBounds = android.graphics.Rect(ancRect)
                                    effectiveClickable = true
                                    break
                                }
                            }
                            parent = parent.parent
                            depth++
                        }
                    }

                    // Grab nearby row/card context label for duplicate icon/dot disambiguation
                    var contextLabel = ""
                    val p = node.parent
                    if (p != null) {
                        for (i in 0 until p.childCount.coerceAtMost(6)) {
                            val sib = p.getChild(i) ?: continue
                            if (sib == node) continue
                            val st = sib.text?.toString().orEmpty().trim()
                                .ifBlank { sib.contentDescription?.toString().orEmpty().trim() }
                            if (st.length >= 3 && !st.equals(txt, ignoreCase = true) && !st.equals(desc, ignoreCase = true)) {
                                sib.getBoundsInScreen(siblingRect)
                                if (siblingRect.width() > 0 && siblingRect.height() > 0) {
                                    contextLabel = st.take(40)
                                    break
                                }
                            }
                        }
                    }

                    out.add(
                        com.venomai.free.cursor.CursorUiNodeInfo(
                            text = txt,
                            contentDescription = desc,
                            viewId = viewId,
                            className = cls,
                            isClickable = effectiveClickable,
                            isEditable = node.isEditable,
                            isVisibleToUser = true,
                            contextLabel = contextLabel,
                            left = targetBounds.left,
                            top = targetBounds.top,
                            right = targetBounds.right,
                            bottom = targetBounds.bottom
                        )
                    )
                }
            }
            return out
        }

        private val lastViewClickedAtMs = AtomicLong(0L)

        fun getLastViewClickedAtMs(): Long = lastViewClickedAtMs.get()

        suspend fun dispatchCursorTapGestureAwait(
            x: Float,
            y: Float,
            durationMs: Long = 70L,
            manageShield: Boolean = true
        ): com.venomai.free.cursor.CursorGestureOutcome {
            val svc = instance ?: return com.venomai.free.cursor.CursorGestureOutcome.FAILED_START
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                return com.venomai.free.cursor.CursorGestureOutcome.FAILED_START
            }
            val safeDur = durationMs.coerceIn(50L, 900L)
            com.venomai.free.cursor.LiveCursorOverlayController.suppressOutsideTouchFor(safeDur)
            val resultDeferred = CompletableDeferred<com.venomai.free.cursor.CursorGestureOutcome>()
            if (manageShield) {
                com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(true)
                kotlinx.coroutines.delay(40L)
            }
            return try {
                val path = android.graphics.Path().apply { moveTo(x, y) }
                val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, safeDur)
                val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
                val callback = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.i("VenomCursor", "tap callback=COMPLETED (${x.toInt()},${y.toInt()}) dur=${safeDur}ms")
                        resultDeferred.complete(com.venomai.free.cursor.CursorGestureOutcome.COMPLETED)
                    }

                    override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.w("VenomCursor", "tap callback=CANCELLED (${x.toInt()},${y.toInt()}) dur=${safeDur}ms")
                        resultDeferred.complete(com.venomai.free.cursor.CursorGestureOutcome.CANCELLED)
                    }
                }
                val started = runCatching { svc.dispatchGesture(gesture, callback, null) }.getOrDefault(false)
                if (!started) {
                    android.util.Log.w("VenomCursor", "tap callback=FAILED_START (${x.toInt()},${y.toInt()})")
                    return com.venomai.free.cursor.CursorGestureOutcome.FAILED_START
                }
                val outcome = withTimeoutOrNull(1_200L) { resultDeferred.await() }
                if (outcome == null) {
                    android.util.Log.w("VenomCursor", "tap callback=TIMEOUT (${x.toInt()},${y.toInt()})")
                    com.venomai.free.cursor.CursorGestureOutcome.TIMEOUT
                } else {
                    outcome
                }
            } finally {
                if (manageShield) {
                    com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                }
            }
        }

        /**
         * Real Accessibility ACTION_CLICK fallback targeting the smallest visible clickable node
         * (climbing up to 4 parent levels) whose screen bounds contain (x, y).
         */
        fun performActionClickAtPoint(x: Float, y: Float): Boolean {
            val svc = instance ?: return false
            val root = runCatching { svc.rootInActiveWindow }.getOrNull() ?: return false
            val rootRect = android.graphics.Rect()
            runCatching { root.getBoundsInScreen(rootRect) }
            val rootArea = (rootRect.width().coerceAtLeast(1) * rootRect.height().coerceAtLeast(1))
            val ix = x.toInt()
            val iy = y.toInt()

            var bestNode: AccessibilityNodeInfo? = null
            var bestArea = Int.MAX_VALUE
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            val rect = android.graphics.Rect()
            val ancRect = android.graphics.Rect()
            var visited = 0
            while (queue.isNotEmpty() && visited < 220) {
                val node = queue.removeFirst()
                visited++
                runCatching {
                    for (i in 0 until node.childCount) {
                        node.getChild(i)?.let { queue.add(it) }
                    }
                    if (!node.isVisibleToUser) return@runCatching
                    node.getBoundsInScreen(rect)
                    if (!rect.contains(ix, iy) || rect.width() <= 0 || rect.height() <= 0) return@runCatching
                    var candidate: AccessibilityNodeInfo? = if (node.isClickable) node else null
                    var candArea = rect.width() * rect.height()
                    if (candidate == null) {
                        var parent = node.parent
                        var depth = 0
                        while (parent != null && depth < 4) {
                            if (parent.isClickable && parent.isVisibleToUser) {
                                parent.getBoundsInScreen(ancRect)
                                val a = ancRect.width().coerceAtLeast(0) * ancRect.height().coerceAtLeast(0)
                                if (a in 1..(rootArea * 3 / 4)) {
                                    candidate = parent
                                    candArea = a
                                    break
                                }
                            }
                            parent = parent.parent
                            depth++
                        }
                    }
                    if (candidate != null && candArea in 1 until bestArea && candArea <= (rootArea * 3 / 4)) {
                        bestNode = candidate
                        bestArea = candArea
                    }
                }
            }
            val target = bestNode ?: run {
                android.util.Log.w("VenomCursor", "actionClickFallback target=null xy=($ix,$iy)")
                return false
            }
            val clicked = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
            android.util.Log.i(
                "VenomCursor",
                "actionClickFallback ok=$clicked xy=($ix,$iy) id=${target.viewIdResourceName} label=${target.contentDescription ?: target.text}"
            )
            return clicked
        }

        fun dispatchCursorTapGesture(x: Float, y: Float, durationMs: Long = 95L): Boolean {
            val svc = instance ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
            val safeDur = durationMs.coerceIn(50L, 900L)
            com.venomai.free.cursor.LiveCursorOverlayController.suppressOutsideTouchFor(safeDur)
            com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(true)
            return runCatching {
                val path = android.graphics.Path().apply { moveTo(x, y) }
                val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, safeDur)
                val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
                val cb = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.i("VenomCursor", "tap onCompleted (${x.toInt()},${y.toInt()})")
                        com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                    }

                    override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.w("VenomCursor", "tap onCancelled (${x.toInt()},${y.toInt()})")
                        com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                    }
                }
                val ok = svc.dispatchGesture(gesture, cb, null)
                if (!ok) com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                ok
            }.getOrElse {
                com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                false
            }
        }

        fun dispatchCursorSwipeGesture(
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float,
            durationMs: Long = 340L
        ): Boolean {
            val svc = instance ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
            val safeDur = durationMs.coerceIn(180L, 900L)
            com.venomai.free.cursor.LiveCursorOverlayController.suppressOutsideTouchFor(safeDur)
            com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(true)
            return runCatching {
                val path = android.graphics.Path().apply {
                    moveTo(startX, startY)
                    lineTo(endX, endY)
                }
                val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, safeDur)
                val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
                val cb = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.i("VenomCursor", "swipe onCompleted (${startX.toInt()},${startY.toInt()})->(${endX.toInt()},${endY.toInt()})")
                        com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                    }

                    override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.w("VenomCursor", "swipe onCancelled")
                        com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                    }
                }
                val ok = svc.dispatchGesture(gesture, cb, null)
                if (!ok) com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                ok
            }.getOrElse {
                com.venomai.free.cursor.LiveCursorOverlayController.setShieldGesturePassThrough(false)
                false
            }
        }

        private fun findFirstEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var fallback: AccessibilityNodeInfo? = null
            var visited = 0
            while (queue.isNotEmpty() && visited < 220) {
                val node = queue.removeFirst()
                visited++
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
                if (!node.isVisibleToUser) continue
                val cls = node.className?.toString().orEmpty()
                val vid = node.viewIdResourceName.orEmpty().lowercase()
                val isEdit = node.isEditable || cls.contains("EditText", ignoreCase = true)
                if (!isEdit) continue
                if (vid.contains("search_edit_text") || vid.contains("search_src_text") || vid.contains("url_bar") || node.isFocused) {
                    return node
                }
                if (fallback == null) fallback = node
            }
            return fallback
        }

        suspend fun waitAndTypeIntoInput(text: String, maxWaitMs: Long = 2_500L): Boolean {
            val svc = instance ?: return false
            val started = System.currentTimeMillis()
            while (System.currentTimeMillis() - started <= maxWaitMs) {
                val root = runCatching { svc.rootInActiveWindow }.getOrNull()
                val edit = root?.let { findFirstEditableNode(it) }
                if (edit != null) {
                    if (edit.isPassword) return false
                    if (!edit.isFocused) {
                        runCatching { edit.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                        runCatching { edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
                        kotlinx.coroutines.delay(90L)
                    }
                    val args = android.os.Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                    }
                    val injected = runCatching { edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
                    if (injected) {
                        kotlinx.coroutines.delay(80L)
                        val verifyText = runCatching { edit.text?.toString().orEmpty() }.getOrDefault("")
                        if (verifyText.isNotEmpty() || text.isEmpty()) {
                            android.util.Log.i("VenomCursor", "type verified len=${verifyText.length} id=${edit.viewIdResourceName}")
                            return true
                        }
                    }
                }
                kotlinx.coroutines.delay(150L)
            }
            android.util.Log.w("VenomCursor", "search_input_not_focused after ${maxWaitMs}ms")
            return false
        }

        fun submitFocusedInput(): Boolean {
            val svc = instance ?: return false
            return runCatching {
                val root = svc.rootInActiveWindow ?: return@runCatching false
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findFirstEditableNode(root)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && focused != null) {
                    if (focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                        android.util.Log.i("VenomCursor", "submit via ACTION_IME_ENTER")
                        return@runCatching true
                    }
                }
                for (kw in listOf("Search", "Go", "Enter", "Submit", "खोजें", "सर्च")) {
                    val btn = findNodeContainingDescription(root, kw)
                    val clickable = btn?.let { svc.findClickableSelfOrAncestor(it) }
                    if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        android.util.Log.i("VenomCursor", "submit via button '$kw'")
                        return@runCatching true
                    }
                }
                // Fallback: click first autocomplete suggestion row below search EditText (e.g. YouTube/Chrome)
                val editBounds = android.graphics.Rect()
                focused?.getBoundsInScreen(editBounds)
                if (editBounds.height() > 0) {
                    val q = ArrayDeque<AccessibilityNodeInfo>()
                    q.add(root)
                    val r = android.graphics.Rect()
                    var seen = 0
                    while (q.isNotEmpty() && seen < 120) {
                        val n = q.removeFirst()
                        seen++
                        for (i in 0 until n.childCount) n.getChild(i)?.let { q.add(it) }
                        if (!n.isVisibleToUser || !n.isClickable || n.isEditable) continue
                        n.getBoundsInScreen(r)
                        if (r.top > editBounds.bottom && r.top < editBounds.bottom + 260 && r.width() > 260) {
                            if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                                android.util.Log.i("VenomCursor", "submit via first autocomplete suggestion")
                                return@runCatching true
                            }
                        }
                    }
                }
                android.util.Log.w("VenomCursor", "submitFocusedInput failed (no IME/button/suggestion)")
                false
            }.getOrDefault(false)
        }
    }
}
