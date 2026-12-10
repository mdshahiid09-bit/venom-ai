package com.venomai.free.data.tools

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Phase 5: Hybrid Screen Vision ("Eyes") & 100% Accurate Screen Action Engine.
 * Extracts live AccessibilityNodeInfo hierarchy (text, contentDescription, class, clickable/editable,
 * centerX/centerY bounding boxes) and executes ACTION_CLICK / ACTION_SET_TEXT with
 * AccessibilityService.dispatchGesture(GestureDescription) coordinate fallback.
 */
data class ScreenUiElement(
    val index: Int,
    val label: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val centerX: Int,
    val centerY: Int
)

object ScreenVisionManager {

    fun captureScreenSummary(service: AccessibilityService, maxElements: Int = 65): String {
        val nonVenomAppRoot = runCatching {
            service.windows
                ?.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
                ?.sortedByDescending { it.layer }
                ?.mapNotNull { it.root }
                ?.firstOrNull { it.packageName?.toString() != "com.venomai.free" }
        }.getOrNull()
        val activeRoot = service.rootInActiveWindow
        val root = when {
            activeRoot != null && activeRoot.packageName?.toString() != "com.venomai.free" -> activeRoot
            nonVenomAppRoot != null -> nonVenomAppRoot
            activeRoot != null -> activeRoot
            else -> service.windows?.firstOrNull { it.isActive }?.root ?: service.windows?.firstOrNull()?.root
        } ?: return "Unable to read screen: no active window found. Ensure Venom Accessibility Service is enabled."
        val pkg = root.packageName?.toString().orEmpty().ifBlank { "unknown" }
        val elements = mutableListOf<ScreenUiElement>()
        collectNodes(root, elements, maxElements)
        if (elements.isEmpty()) {
            return "Active app: $pkg. No readable text or interactive elements detected on screen."
        }
        val sb = StringBuilder()
        sb.append("Active app: ").append(pkg).append(" (").append(elements.size).append(" UI elements):\n")
        elements.forEach { el ->
            val flags = buildList {
                if (el.clickable) add("tap")
                if (el.editable) add("input")
            }.joinToString(",")
            val flagStr = if (flags.isNotEmpty()) " [$flags]" else ""
            sb.append("#").append(el.index)
                .append(" \"").append(el.label.take(70)).append("\"")
                .append(flagStr)
                .append(" @(").append(el.centerX).append(",").append(el.centerY).append(")\n")
        }
        return sb.toString().trim()
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo?,
        out: MutableList<ScreenUiElement>,
        maxElements: Int
    ) {
        if (node == null || out.size >= maxElements) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val label = when {
            text.isNotEmpty() && desc.isNotEmpty() && !text.equals(desc, ignoreCase = true) -> "$text ($desc)"
            text.isNotEmpty() -> text
            desc.isNotEmpty() -> desc
            else -> ""
        }
        if (label.isNotEmpty() || node.isClickable || node.isEditable) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (bounds.width() > 4 && bounds.height() > 4 && (label.isNotEmpty() || node.isEditable)) {
                out.add(
                    ScreenUiElement(
                        index = out.size + 1,
                        label = label.ifBlank { "Text Input" },
                        className = node.className?.toString()?.substringAfterLast('.').orEmpty(),
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        centerX = bounds.centerX(),
                        centerY = bounds.centerY()
                    )
                )
            }
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxElements) break
            collectNodes(node.getChild(i), out, maxElements)
        }
    }

    fun tapByCoordinates(service: AccessibilityService, x: Int, y: Int, longPress: Boolean = false): Boolean {
        val fx = x.coerceAtLeast(1).toFloat()
        val fy = y.coerceAtLeast(1).toFloat()
        val path = Path().apply { moveTo(fx, fy) }
        val durationMs = if (longPress) 700L else 60L
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
    }

    fun tapElementByLabel(service: AccessibilityService, targetLabel: String, longPress: Boolean = false): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val matched = findBestMatchingNode(root, targetLabel.trim()) ?: return false
        val bounds = Rect()
        matched.getBoundsInScreen(bounds)

        if (!longPress) {
            var cur: AccessibilityNodeInfo? = matched
            while (cur != null) {
                if (cur.isClickable) {
                    if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                    break
                }
                cur = cur.parent
            }
        } else {
            var cur: AccessibilityNodeInfo? = matched
            while (cur != null) {
                if (cur.isLongClickable) {
                    if (cur.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
                    break
                }
                cur = cur.parent
            }
        }
        // Fallback: dispatch exact coordinate gesture for custom/WebView/game UIs
        return if (bounds.width() > 0 && bounds.height() > 0) {
            tapByCoordinates(service, bounds.centerX(), bounds.centerY(), longPress)
        } else {
            false
        }
    }

    fun typeTextIntoTarget(service: AccessibilityService, targetLabel: String?, text: String): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val node = if (!targetLabel.isNullOrBlank()) {
            findBestMatchingNode(root, targetLabel.trim(), preferEditable = true)
        } else {
            findFirstEditableNode(root)
        } ?: return false

        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scrollDirection(service: AccessibilityService, direction: String): Boolean {
        val dm = service.resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels / 2f
        val path = Path()
        when (direction.trim().lowercase()) {
            "up" -> {
                path.moveTo(cx, dm.heightPixels * 0.30f)
                path.lineTo(cx, dm.heightPixels * 0.78f)
            }
            "left" -> {
                path.moveTo(dm.widthPixels * 0.80f, cy)
                path.lineTo(dm.widthPixels * 0.20f, cy)
            }
            "right" -> {
                path.moveTo(dm.widthPixels * 0.20f, cy)
                path.lineTo(dm.widthPixels * 0.80f, cy)
            }
            else -> { // down
                path.moveTo(cx, dm.heightPixels * 0.78f)
                path.lineTo(cx, dm.heightPixels * 0.30f)
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
    }

    fun performGlobalNavigation(service: AccessibilityService, action: String): Boolean {
        return when (action.trim().lowercase()) {
            "back" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "home" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "recents", "overview" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            else -> false
        }
    }

    private fun findBestMatchingNode(
        root: AccessibilityNodeInfo,
        query: String,
        preferEditable: Boolean = false
    ): AccessibilityNodeInfo? {
        val q = query.lowercase()
        var partial: AccessibilityNodeInfo? = null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            val t = n.text?.toString()?.trim()?.lowercase().orEmpty()
            val d = n.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val hint = n.hintText?.toString()?.trim()?.lowercase().orEmpty()
            val exact = (t == q || d == q || hint == q)
            val contains = (t.contains(q) || d.contains(q) || hint.contains(q))
            if (exact && (!preferEditable || n.isEditable)) return n
            if (contains && partial == null && (!preferEditable || n.isEditable)) partial = n
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return partial ?: if (preferEditable) findFirstEditableNode(root) else null
    }

    private fun findFirstEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n.isEditable && n.isVisibleToUser) return n
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }
}
