package com.venomai.free.data.tools

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.atomic.AtomicLong

class VenomAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val expiresAt = pendingSendExpiresAtMs.get()
        if (expiresAt == 0L) return

        val now = System.currentTimeMillis()
        if (now > expiresAt) {
            pendingSendExpiresAtMs.set(0L)
            return
        }

        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return

        val sendNode = findSendButton(root, pkg)
        if (sendNode != null && sendNode.isEnabled) {
            if (pendingSendExpiresAtMs.compareAndSet(expiresAt, 0L)) {
                sendNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        }
    }

    private fun findSendButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val byId = root.findAccessibilityNodeInfosByViewId("$pkg:id/send")
        if (!byId.isNullOrEmpty()) {
            return byId.firstOrNull { it.isClickable && it.isEnabled } ?: byId.first()
        }
        return findClickableByContentDescription(root, "Send")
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
        pendingSendExpiresAtMs.set(0L)
    }

    companion object {
        private val pendingSendExpiresAtMs = AtomicLong(0L)

        fun armAutoSend(windowMs: Long = 15_000L) {
            pendingSendExpiresAtMs.set(System.currentTimeMillis() + windowMs)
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
