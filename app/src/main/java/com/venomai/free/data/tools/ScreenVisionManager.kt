package com.venomai.free.data.tools

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import com.venomai.free.automation.GestureSpeedMode
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Phase 5 V2: Hybrid Screen Vision ("Eyes") & 100% Accurate Screen Action Engine.
 * - Always resolves the real active foreground app window (skipping Venom's own overlay).
 * - Filters strictly for visible, on-screen nodes and deduplicates overlapping bounds.
 * - Detects multiple same-name buttons and returns crisp disambiguation choices so Venom asks before tapping.
 * - Supports #index direct tap, coordinate tap, ACTION_CLICK + dispatchGesture fallback,
 *   multi-scroll (up/down/left/right x count), and smart scroll_and_tap.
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

data class ScreenActionOutcome(
    val success: Boolean,
    val message: String,
    val chatNotice: String,
    val needsDisambiguation: Boolean = false
)

object ScreenVisionManager {

    @Volatile
    private var lastCapturedElements: List<ScreenUiElement> = emptyList()

    fun resolveActiveTargetRoot(service: AccessibilityService): AccessibilityNodeInfo? {
        val nonVenomAppRoot = runCatching {
            service.windows
                ?.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                ?.sortedByDescending { it.layer }
                ?.mapNotNull { it.root }
                ?.firstOrNull { it.packageName?.toString() != "com.venomai.free" }
        }.getOrNull()
        val activeRoot = service.rootInActiveWindow
        return when {
            activeRoot != null && activeRoot.packageName?.toString() != "com.venomai.free" -> activeRoot
            nonVenomAppRoot != null -> nonVenomAppRoot
            activeRoot != null -> activeRoot
            else -> service.windows?.firstOrNull { it.isActive }?.root
                ?: service.windows?.firstOrNull()?.root
        }
    }

    /**
     * V3 All-Window Top-Down Scanner: returns all visible interactive roots (dialogs, popups,
     * bottom sheets, permission boxes, and main app windows) ordered from topmost layer down.
     */
    fun resolveAllTargetRoots(service: AccessibilityService): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        val seenPkgLayer = mutableSetOf<String>()
        runCatching {
            service.windows
                ?.filter {
                    it.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                        it.type == AccessibilityWindowInfo.TYPE_SYSTEM
                }
                ?.sortedByDescending { it.layer }
                ?.forEach { win ->
                    val r = win.root ?: return@forEach
                    val pkg = r.packageName?.toString().orEmpty()
                    if (pkg == "com.venomai.free" || pkg == "com.android.systemui" && !win.isActive) return@forEach
                    val key = "$pkg:${win.id}"
                    if (seenPkgLayer.add(key)) roots.add(r)
                }
        }
        val activeRoot = service.rootInActiveWindow
        if (activeRoot != null && activeRoot.packageName?.toString() != "com.venomai.free") {
            val activePkg = activeRoot.packageName?.toString().orEmpty()
            if (roots.none { it.packageName?.toString() == activePkg }) {
                roots.add(0, activeRoot)
            }
        }
        if (roots.isEmpty() && activeRoot != null) roots.add(activeRoot)
        return roots
    }

    fun getLastCapturedElementCount(): Int = lastCapturedElements.size

    fun captureScreenSummary(service: AccessibilityService, maxElements: Int = 120): String {
        val root = resolveActiveTargetRoot(service)
            ?: return "Unable to read screen: no active window found. Ensure Venom Accessibility Service is enabled."
        val pkg = root.packageName?.toString().orEmpty().ifBlank { "unknown" }
        val dm = service.resources.displayMetrics
        val elements = mutableListOf<ScreenUiElement>()
        collectNodes(root, elements, maxElements, dm.widthPixels, dm.heightPixels)
        lastCapturedElements = elements.toList()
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
        maxElements: Int,
        screenW: Int,
        screenH: Int
    ) {
        if (node == null || out.size >= maxElements) return
        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = node.hintText?.toString()?.trim().orEmpty()
            val tip = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                node.tooltipText?.toString()?.trim().orEmpty()
            } else ""
            val resId = node.viewIdResourceName
                ?.substringAfterLast('/')
                ?.replace('_', ' ')
                ?.replace('-', ' ')
                ?.trim()
                .orEmpty()
                .takeIf { it.length in 2..40 && !it.all { ch -> ch.isDigit() } }
                .orEmpty()
            val shortClass = node.className?.toString()?.substringAfterLast('.').orEmpty()
            val isPasswordField = node.isPassword

            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val onScreen = bounds.width() > 6 && bounds.height() > 6 &&
                bounds.right > 0 && bounds.bottom > 0 &&
                bounds.left < screenW && bounds.top < screenH

            val isClickable = node.isClickable || hasClickableAncestor(node)
            val isIconLike = (shortClass.contains("Image", ignoreCase = true) ||
                shortClass.contains("Button", ignoreCase = true) ||
                node.childCount == 0) &&
                bounds.width() in 16..(screenW * 45 / 100) &&
                bounds.height() in 16..(screenH * 20 / 100)

            val label = when {
                isPasswordField -> "Sensitive Password Input"
                text.isNotEmpty() && desc.isNotEmpty() && !text.equals(desc, ignoreCase = true) -> "$text ($desc)"
                text.isNotEmpty() -> text
                desc.isNotEmpty() -> desc
                tip.isNotEmpty() -> tip
                hint.isNotEmpty() -> "Input: $hint"
                resId.isNotEmpty() && (isClickable || node.isEditable) -> resId
                node.isEditable -> "Text Input"
                node.isClickable && isIconLike -> "Icon ($shortClass)"
                else -> ""
            }

            if (label.isNotEmpty() && onScreen) {
                val cx = bounds.centerX().coerceIn(1, (screenW - 1).coerceAtLeast(1))
                val cy = bounds.centerY().coerceAtLeast(1).coerceAtMost((screenH - 1).coerceAtLeast(1))
                val dup = out.any {
                    it.label.equals(label, ignoreCase = true) &&
                        abs(it.centerX - cx) < 18 && abs(it.centerY - cy) < 18
                }
                if (!dup) {
                    out.add(
                        ScreenUiElement(
                            index = out.size + 1,
                            label = label,
                            className = shortClass,
                            clickable = isClickable,
                            editable = node.isEditable,
                            centerX = cx,
                            centerY = cy
                        )
                    )
                }
            }
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxElements) break
            collectNodes(node.getChild(i), out, maxElements, screenW, screenH)
        }
    }

    private fun hasClickableAncestor(node: AccessibilityNodeInfo?): Boolean {
        var cur = node?.parent
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable && cur.isEnabled) return true
            cur = cur.parent
            depth++
        }
        return false
    }

    fun tapByCoordinates(
        service: AccessibilityService,
        x: Int,
        y: Int,
        longPress: Boolean = false,
        speedMode: GestureSpeedMode = GestureSpeedMode.BALANCED
    ): Boolean {
        val dm = service.resources.displayMetrics
        val fx = x.coerceIn(1, (dm.widthPixels - 1).coerceAtLeast(1)).toFloat()
        val fy = y.coerceIn(1, (dm.heightPixels - 1).coerceAtLeast(1)).toFloat()
        val path = Path().apply { moveTo(fx, fy) }
        val durationMs = if (longPress) speedMode.longPressMs else speedMode.tapMs
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
    }

    suspend fun tapByCoordinatesSuspend(
        service: AccessibilityService,
        x: Int,
        y: Int,
        longPress: Boolean = false,
        speedMode: GestureSpeedMode = GestureSpeedMode.BALANCED
    ): Boolean {
        val dm = service.resources.displayMetrics
        val fx = x.coerceIn(1, (dm.widthPixels - 1).coerceAtLeast(1)).toFloat()
        val fy = y.coerceIn(1, (dm.heightPixels - 1).coerceAtLeast(1)).toFloat()
        val path = Path().apply { moveTo(fx, fy) }
        val durationMs = if (longPress) speedMode.longPressMs else speedMode.tapMs
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureAwait(service, gesture, timeoutMs = durationMs + 1_200L)
    }

    fun tapElementByLabel(service: AccessibilityService, targetLabel: String, longPress: Boolean = false): Boolean {
        val root = resolveActiveTargetRoot(service) ?: return false
        val matches = findVisibleMatchingNodes(service, root, targetLabel.trim(), preferEditable = false)
        val matched = matches.firstOrNull() ?: return false
        return performTapOnNode(service, matched.node, matched.bounds, longPress)
    }

    suspend fun tapElementByLabelDetailed(
        service: AccessibilityService,
        targetLabel: String,
        longPress: Boolean = false
    ): ScreenActionOutcome {
        val clean = targetLabel.trim()
        // Support direct #index tap from read_screen_tool or disambiguation prompt (e.g. "#3")
        if (clean.startsWith("#")) {
            val idx = clean.removePrefix("#").trim().toIntOrNull()
            val el = idx?.let { id -> lastCapturedElements.firstOrNull { it.index == id } }
            if (el != null) {
                val ok = tapByCoordinatesSuspend(service, el.centerX, el.centerY, longPress)
                return if (ok) {
                    ScreenActionOutcome(true, "Tapped #${el.index} '${el.label}' at (${el.centerX}, ${el.centerY}).", "Tapped ${el.label}")
                } else {
                    ScreenActionOutcome(false, "Could not tap #${el.index} '${el.label}'. Ensure Accessibility gesture permission is active.", "Tap failed")
                }
            }
        }

        val roots = resolveAllTargetRoots(service)
        if (roots.isEmpty()) {
            return ScreenActionOutcome(false, "No active app window found to tap '$clean'.", "No active window")
        }

        var matches = roots.flatMap { r -> findVisibleMatchingNodes(service, r, clean, preferEditable = false) }
            .sortedByDescending { it.score }
        if (matches.isEmpty()) {
            // V3 Auto-Scroll Retry: scroll down once cleanly if button is slightly below viewport
            if (scrollDirectionSuspend(service, "down", count = 1).success) {
                kotlinx.coroutines.delay(380L)
                val refreshedRoots = resolveAllTargetRoots(service)
                matches = refreshedRoots.flatMap { r -> findVisibleMatchingNodes(service, r, clean, preferEditable = false) }
                    .sortedByDescending { it.score }
            }
        }
        if (matches.isEmpty()) {
            val primaryRoot = roots.first()
            val dm = service.resources.displayMetrics
            val visibleButtons = mutableListOf<ScreenUiElement>()
            collectNodes(primaryRoot, visibleButtons, 18, dm.widthPixels, dm.heightPixels)
            val buttonHints = visibleButtons.filter { it.clickable }.take(5).joinToString(", ") { "'${it.label}'" }
            val hintSuffix = if (buttonHints.isNotBlank()) " Visible buttons: $buttonHints." else ""
            return ScreenActionOutcome(
                success = false,
                message = "Button '$clean' not found on current screen.$hintSuffix Try 'scroll_and_tap' or call read_screen_tool first.",
                chatNotice = "Not found: $clean"
            )
        }

        // Disambiguate when 2+ distinct visible buttons share the exact same target name!
        val exactMatches = matches.filter { it.isExact }
        val candidates = if (exactMatches.isNotEmpty()) exactMatches else matches
        if (candidates.size >= 2) {
            val dm = service.resources.displayMetrics
            val h = dm.heightPixels.coerceAtLeast(1)
            val summaryLines = candidates.take(5).mapIndexed { i, c ->
                val zone = when {
                    c.bounds.centerY() < h * 0.33f -> "top"
                    c.bounds.centerY() > h * 0.67f -> "bottom"
                    else -> "middle"
                }
                "#${i + 1} '${c.label}' ($zone, @${c.bounds.centerX()},${c.bounds.centerY()})"
            }
            // Cache disambiguation candidates as #1..#N so user's next choice ("#1" or "#2") taps immediately!
            lastCapturedElements = candidates.take(5).mapIndexed { i, c ->
                ScreenUiElement(
                    index = i + 1,
                    label = c.label,
                    className = c.node.className?.toString()?.substringAfterLast('.').orEmpty(),
                    clickable = true,
                    editable = c.node.isEditable,
                    centerX = c.bounds.centerX(),
                    centerY = c.bounds.centerY()
                )
            }
            return ScreenActionOutcome(
                success = false,
                needsDisambiguation = true,
                message = "MULTIPLE_MATCHES: Found ${candidates.size} matching buttons for '$clean' on screen: ${summaryLines.joinToString("; ")}. Ask the user which one to tap (#1, #2, etc.), then call screen_action_tool with target_label='#1' (or chosen #N).",
                chatNotice = "Multiple '$clean' buttons"
            )
        }

        val chosen = candidates.first()
        val ok = performTapOnNodeSuspend(service, chosen.node, chosen.bounds, longPress)
        return if (ok) {
            ScreenActionOutcome(
                success = true,
                message = "Successfully ${if (longPress) "long-pressed" else "tapped"} '${chosen.label}' at (${chosen.bounds.centerX()}, ${chosen.bounds.centerY()}).",
                chatNotice = "Tapped ${chosen.label}"
            )
        } else {
            ScreenActionOutcome(
                success = false,
                message = "Found '${chosen.label}' but tap failed. Please verify Accessibility Service is enabled.",
                chatNotice = "Tap failed"
            )
        }
    }

    private fun performTapOnNode(
        service: AccessibilityService,
        node: AccessibilityNodeInfo,
        bounds: Rect,
        longPress: Boolean
    ): Boolean {
        val action = if (longPress) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 6) {
            val capable = if (longPress) cur.isLongClickable else cur.isClickable
            if (capable && cur.isEnabled) {
                if (cur.performAction(action)) return true
                break
            }
            cur = cur.parent
            depth++
        }
        return if (bounds.width() > 0 && bounds.height() > 0) {
            tapByCoordinates(service, bounds.centerX(), bounds.centerY(), longPress)
        } else {
            false
        }
    }

    private suspend fun performTapOnNodeSuspend(
        service: AccessibilityService,
        node: AccessibilityNodeInfo,
        bounds: Rect,
        longPress: Boolean
    ): Boolean {
        val dm = service.resources.displayMetrics
        val safeX = bounds.centerX().coerceIn(4, (dm.widthPixels - 4).coerceAtLeast(5))
        val safeY = bounds.centerY().coerceIn(4, (dm.heightPixels - 4).coerceAtLeast(5))
        if (bounds.width() > 6 && bounds.height() > 6) {
            // V3 Gesture-First Tap: real finger touch works reliably on Compose, WebView, YouTube & Instagram
            if (tapByCoordinatesSuspend(service, safeX, safeY, longPress)) return true
        }
        val action = if (longPress) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 6) {
            val capable = if (longPress) cur.isLongClickable else cur.isClickable
            if (capable && cur.isEnabled) {
                if (cur.performAction(action)) return true
                break
            }
            cur = cur.parent
            depth++
        }
        return false
    }

    fun typeTextIntoTarget(service: AccessibilityService, targetLabel: String?, text: String): Boolean {
        val root = resolveActiveTargetRoot(service) ?: return false
        val node = if (!targetLabel.isNullOrBlank()) {
            findVisibleMatchingNodes(service, root, targetLabel.trim(), preferEditable = true).firstOrNull()?.node
                ?: findFirstEditableNode(root)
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

    fun scrollDirection(
        service: AccessibilityService,
        direction: String,
        speedMode: GestureSpeedMode = GestureSpeedMode.BALANCED
    ): Boolean {
        val gesture = buildScrollGesture(service, direction, speedMode)
        val dispatched = runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
        if (dispatched) return true
        return fallbackNodeScroll(service, direction)
    }

    suspend fun scrollDirectionSuspend(
        service: AccessibilityService,
        direction: String,
        count: Int = 1,
        speedMode: GestureSpeedMode = GestureSpeedMode.BALANCED
    ): ScreenActionOutcome {
        val safeCount = count.coerceIn(1, 10)
        val cleanDir = normalizeDirection(direction)
        var done = 0
        for (i in 0 until safeCount) {
            val gesture = buildScrollGesture(service, cleanDir, speedMode)
            var ok = dispatchGestureAwait(service, gesture, timeoutMs = speedMode.scrollDurationMs + 1_200L)
            if (!ok) {
                ok = fallbackNodeScroll(service, cleanDir)
            }
            if (ok) done++
            if (i + 1 < safeCount) delay(speedMode.scrollDelayMs)
        }
        return if (done > 0) {
            ScreenActionOutcome(
                success = true,
                message = "Scrolled $cleanDir $done time(s).",
                chatNotice = "Scrolled $cleanDir ($done×)"
            )
        } else {
            ScreenActionOutcome(
                success = false,
                message = "Could not scroll $cleanDir. Toggle Venom Accessibility Service OFF & ON once after update so gesture permission activates.",
                chatNotice = "Scroll failed"
            )
        }
    }

    suspend fun scrollAndTapSuspend(
        service: AccessibilityService,
        targetLabel: String,
        direction: String = "down",
        maxScrolls: Int = 6
    ): ScreenActionOutcome {
        val clean = targetLabel.trim()
        if (clean.isBlank()) {
            return ScreenActionOutcome(false, "target_label is required for scroll_and_tap.", "Missing target")
        }
        val cleanDir = normalizeDirection(direction)
        val limit = maxScrolls.coerceIn(1, 10)
        for (attempt in 0..limit) {
            val root = resolveActiveTargetRoot(service)
            if (root != null) {
                val matches = findVisibleMatchingNodes(service, root, clean, preferEditable = false)
                if (matches.isNotEmpty()) {
                    return tapElementByLabelDetailed(service, clean, longPress = false)
                }
            }
            if (attempt < limit) {
                val scrollRes = scrollDirectionSuspend(service, cleanDir, count = 1)
                if (!scrollRes.success) {
                    return ScreenActionOutcome(false, "Stopped searching for '$clean': ${scrollRes.message}", "Scroll failed")
                }
                delay(480L)
            }
        }
        return ScreenActionOutcome(
            success = false,
            message = "Scrolled $cleanDir $limit times but could not find '$clean' on screen.",
            chatNotice = "Not found: $clean"
        )
    }

    private fun normalizeDirection(direction: String): String {
        val d = direction.trim().lowercase()
        return when {
            d.contains("up") || d.contains("upar") || d.contains("top") -> "up"
            d.contains("left") || d.contains("baay") -> "left"
            d.contains("right") || d.contains("daay") -> "right"
            else -> "down"
        }
    }

    /**
     * Standard Android / Reels / Shorts scroll mapping:
     * - "down" ("neeche scroll karo") -> finger swipes bottom-to-top (76% -> 24%) to reveal content below.
     * - "up" ("upar scroll karo") -> finger swipes top-to-bottom (24% -> 76%) to reveal content above.
     */
    private fun buildScrollGesture(
        service: AccessibilityService,
        direction: String,
        speedMode: GestureSpeedMode = GestureSpeedMode.BALANCED
    ): GestureDescription {
        val dm = service.resources.displayMetrics
        val w = dm.widthPixels.toFloat().coerceAtLeast(100f)
        val h = dm.heightPixels.toFloat().coerceAtLeast(100f)
        val cx = w * 0.50f
        val cy = h * 0.50f
        val curveOffsetX = w * 0.025f
        val curveOffsetY = h * 0.018f
        val path = Path()
        when (normalizeDirection(direction)) {
            "up" -> {
                path.moveTo(cx, h * 0.24f)
                path.quadTo(cx + curveOffsetX, cy, cx, h * 0.76f)
            }
            "left" -> {
                path.moveTo(w * 0.82f, cy)
                path.quadTo(cx, cy - curveOffsetY, w * 0.18f, cy)
            }
            "right" -> {
                path.moveTo(w * 0.18f, cy)
                path.quadTo(cx, cy + curveOffsetY, w * 0.82f, cy)
            }
            else -> { // down
                path.moveTo(cx, h * 0.76f)
                path.quadTo(cx - curveOffsetX, cy, cx, h * 0.24f)
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, speedMode.scrollDurationMs)
        return GestureDescription.Builder().addStroke(stroke).build()
    }

    private fun fallbackNodeScroll(service: AccessibilityService, direction: String): Boolean {
        val root = resolveActiveTargetRoot(service) ?: return false
        val scrollAction = when (normalizeDirection(direction)) {
            "up", "right" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        val scrollable = findLargestScrollableNode(root) ?: return false
        return scrollable.performAction(scrollAction)
    }

    private fun findLargestScrollableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0L
        val q = ArrayDeque<AccessibilityNodeInfo>()
        q.add(root)
        while (q.isNotEmpty()) {
            val n = q.removeFirst()
            if (n.isScrollable && n.isVisibleToUser) {
                val r = Rect()
                n.getBoundsInScreen(r)
                val area = r.width().toLong() * r.height().toLong()
                if (area > bestArea) {
                    bestArea = area
                    best = n
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { q.addLast(it) }
        }
        return best
    }

    private suspend fun dispatchGestureAwait(
        service: AccessibilityService,
        gesture: GestureDescription,
        timeoutMs: Long
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val started = runCatching {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        deferred.complete(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        deferred.complete(false)
                    }
                },
                null
            )
        }.getOrDefault(false)
        if (!started) return false
        return withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
    }

    fun performGlobalNavigation(service: AccessibilityService, action: String): Boolean {
        return when (action.trim().lowercase()) {
            "back" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "home" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "recents", "overview" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            else -> false
        }
    }

    private data class MatchedUiCandidate(
        val node: AccessibilityNodeInfo,
        val label: String,
        val bounds: Rect,
        val isExact: Boolean,
        val score: Int
    )

    private fun findVisibleMatchingNodes(
        service: AccessibilityService,
        root: AccessibilityNodeInfo,
        query: String,
        preferEditable: Boolean
    ): List<MatchedUiCandidate> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val dm = service.resources.displayMetrics
        val sw = dm.widthPixels
        val sh = dm.heightPixels
        val results = mutableListOf<MatchedUiCandidate>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n.isVisibleToUser) {
                val t = n.text?.toString()?.trim().orEmpty()
                val d = n.contentDescription?.toString()?.trim().orEmpty()
                val hint = n.hintText?.toString()?.trim().orEmpty()
                val tip = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    n.tooltipText?.toString()?.trim().orEmpty()
                } else ""
                val resId = n.viewIdResourceName?.substringAfterLast('/')?.replace('_', ' ')?.trim().orEmpty()
                val fields = listOf(t.lowercase(), d.lowercase(), hint.lowercase(), tip.lowercase(), resId.lowercase())
                    .filter { it.isNotEmpty() }
                val queryVariants = expandUiSynonyms(q)
                val exact = fields.any { f -> queryVariants.any { v -> f == v } }
                val starts = fields.any { f -> queryVariants.any { v -> f.startsWith(v) } }
                val contains = fields.any { f -> queryVariants.any { v -> f.contains(v) } }
                if ((exact || starts || contains) && (!preferEditable || n.isEditable)) {
                    val b = Rect()
                    n.getBoundsInScreen(b)
                    val onScreen = b.width() > 6 && b.height() > 6 &&
                        b.right > 0 && b.bottom > 0 && b.left < sw && b.top < sh
                    if (onScreen) {
                        val display = t.ifBlank { d }.ifBlank { tip }.ifBlank { hint }.ifBlank { resId }.ifBlank { query }
                        val clickableBonus = if (n.isClickable || hasClickableAncestor(n)) 220 else 0
                        val areaRatio = (b.width().toLong() * b.height().toLong()).toDouble() / (sw.toLong() * sh.toLong()).coerceAtLeast(1L).toDouble()
                        // Prefer crisp buttons & small icons over giant parent layout containers
                        val compactnessBonus = when {
                            areaRatio <= 0.02 -> 180
                            areaRatio <= 0.08 -> 120
                            areaRatio <= 0.20 -> 50
                            else -> -60
                        }
                        val queryWords = q.split(Regex("\\s+")).filter { it.length >= 2 }
                        val allWordsPresent = queryWords.isNotEmpty() && fields.any { f -> queryWords.all { w -> f.contains(w) } }
                        val matchScore = when {
                            exact -> 1200 + clickableBonus + compactnessBonus
                            starts -> 850 + clickableBonus + compactnessBonus
                            allWordsPresent -> 650 + clickableBonus + compactnessBonus
                            else -> 420 + clickableBonus + compactnessBonus
                        }
                        val dup = results.any {
                            abs(it.bounds.centerX() - b.centerX()) < 26 &&
                                abs(it.bounds.centerY() - b.centerY()) < 26
                        }
                        if (!dup) {
                            results.add(MatchedUiCandidate(n, display, b, exact, matchScore))
                        }
                    }
                }
            }
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return results.sortedByDescending { it.score }
    }


    private fun expandUiSynonyms(q: String): List<String> {
        val base = q.trim().lowercase()
        val variants = linkedSetOf(base)
        when {
            base in setOf("three dots", "3 dots", "more options", "menu", "overflow", "dot") ->
                variants.addAll(listOf("more options", "more", "overflow", "menu", "options"))
            base in setOf("send", "bhejo", "bhej do") ->
                variants.addAll(listOf("send", "submit", "post"))
            base in setOf("search", "dhundo", "khojo") ->
                variants.addAll(listOf("search", "find"))
            base in setOf("back", "peeche", "wapas") ->
                variants.addAll(listOf("navigate up", "back", "up"))
            base in setOf("play", "chalao", "chala do", "resume", "start") ->
                variants.addAll(listOf("play", "resume", "play video", "start"))
            base in setOf("pause", "roko", "rok do") ->
                variants.addAll(listOf("pause", "pause video", "stop"))
            base in setOf("like", "heart", "love") ->
                variants.addAll(listOf("like", "heart", "favorite", "love"))
            base in setOf("share", "bhejo share") ->
                variants.addAll(listOf("share", "share video", "forward"))
            base in setOf("settings", "setting", "gear") ->
                variants.addAll(listOf("settings", "preferences", "options"))
            base in setOf("add", "plus", "new", "create") ->
                variants.addAll(listOf("add", "new", "create", "plus", "+"))
            base in setOf("edit", "pencil", "rename") ->
                variants.addAll(listOf("edit", "rename", "modify"))
            base in setOf("delete", "trash", "dustbin", "remove", "hatao") ->
                variants.addAll(listOf("delete", "remove", "trash", "clear"))
            base in setOf("close", "band", "band karo", "cut", "cross") ->
                variants.addAll(listOf("close", "dismiss", "cancel"))
            base in setOf("allow", "haan", "permission do", "accept") ->
                variants.addAll(listOf("allow", "while using the app", "only this time", "grant", "accept", "ok"))
        }
        return variants.toList()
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
