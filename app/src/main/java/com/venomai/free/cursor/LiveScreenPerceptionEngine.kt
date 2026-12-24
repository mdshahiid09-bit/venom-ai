package com.venomai.free.cursor

import kotlin.math.abs

/**
 * Pure-JVM Set-of-Mark live screen perception engine for Venom AI ("Real Eyes").
 *
 * Converts raw Accessibility UI tree nodes into a compact indexed element map
 * (`[1] Search`, `[2] Video 'Pal Pal'`, `[3] More options`, ...) so Gemini Live
 * picks exact `target_id` values instead of guessing blind `(x, y)` coordinates.
 *
 * Zero Android framework imports so all indexing, ancestor-climbing, duplicate
 * disambiguation, and throttling logic can be strictly unit-tested on JVM.
 */
data class RawUiNode(
    val text: String = "",
    val contentDescription: String = "",
    val viewId: String = "",
    val className: String = "",
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isScrollable: Boolean = false,
    val isChecked: Boolean = false,
    val isVisible: Boolean = true,
    val parentChain: List<RawUiNode> = emptyList(),
    val rowContext: String = ""
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = left + (width / 2)
    val centerY: Int get() = top + (height / 2)
}

enum class PerceptionElementRole(val shortTag: String) {
    INPUT("input"),
    BUTTON("btn"),
    ICON("icon"),
    SWITCH("switch"),
    TAB("tab"),
    TEXT("text"),
    SCROLL("scroll")
}

data class PerceptionElement(
    val id: Int,
    val role: PerceptionElementRole,
    val label: String,
    val rawLabel: String,
    val centerX: Int,
    val centerY: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val rowContext: String,
    val viewIdHint: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isChecked: Boolean,
    val isScrollable: Boolean
) {
    fun toCompactPromptLine(): String {
        val ctx = if (rowContext.isNotBlank()) " ctx=\"${rowContext.take(40)}\"" else ""
        val checked = if (isChecked) " [on]" else ""
        return "[$id] ${role.shortTag} \"${label.take(48)}\"$checked ($centerX,$centerY)$ctx"
    }
}

data class ScreenPerceptionSnapshot(
    val timestampMs: Long,
    val packageName: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val elements: List<PerceptionElement>,
    val isSensitiveScreen: Boolean = false
) {
    fun findById(targetId: Int): PerceptionElement? = elements.firstOrNull { it.id == targetId }

    fun toCompactPromptSummary(maxChars: Int = 1800): String {
        if (isSensitiveScreen) {
            return "SCREEN pkg=$packageName ${screenWidth}x$screenHeight SENSITIVE=true (gestures paused)"
        }
        val sb = StringBuilder()
        sb.append("SCREEN pkg=$packageName ${screenWidth}x$screenHeight items=${elements.size}\n")
        for (el in elements) {
            val line = el.toCompactPromptLine() + "\n"
            if (sb.length + line.length > maxChars) break
            sb.append(line)
        }
        return sb.toString().trimEnd()
    }
}

data class TargetResolutionResult(
    val resolved: PerceptionElement? = null,
    val ambiguous: Boolean = false,
    val candidates: List<PerceptionElement> = emptyList(),
    val reason: String = ""
) {
    val isExactHit: Boolean get() = resolved != null && !ambiguous
}

class LiveScreenPerceptionEngine(
    private val maxElements: Int = DEFAULT_MAX_ELEMENTS,
    private val minRefreshIntervalMs: Long = DEFAULT_REFRESH_THROTTLE_MS,
    private val maxAncestorClimbDepth: Int = DEFAULT_MAX_ANCESTOR_CLIMB
) {
    @Volatile
    private var lastSnapshot: ScreenPerceptionSnapshot? = null

    fun shouldRefresh(nowMs: Long, force: Boolean = false): Boolean {
        if (force) return true
        val prev = lastSnapshot ?: return true
        return (nowMs - prev.timestampMs) >= minRefreshIntervalMs
    }

    fun latestSnapshot(): ScreenPerceptionSnapshot? = lastSnapshot

    fun indexSnapshot(
        timestampMs: Long,
        packageName: String,
        screenWidth: Int,
        screenHeight: Int,
        rawNodes: List<RawUiNode>,
        isSensitiveScreen: Boolean = false
    ): ScreenPerceptionSnapshot {
        if (isSensitiveScreen || screenWidth <= 0 || screenHeight <= 0) {
            return ScreenPerceptionSnapshot(
                timestampMs = timestampMs,
                packageName = packageName,
                screenWidth = screenWidth.coerceAtLeast(0),
                screenHeight = screenHeight.coerceAtLeast(0),
                elements = emptyList(),
                isSensitiveScreen = isSensitiveScreen
            ).also { lastSnapshot = it }
        }

        val seenKeys = HashSet<String>()
        val indexed = ArrayList<PerceptionElement>(minOf(rawNodes.size, maxElements))
        var nextId = 1

        for (node in rawNodes) {
            if (indexed.size >= maxElements) break
            if (!node.isVisible) continue

            val actionableNode = resolveClickableTarget(node, screenWidth, screenHeight) ?: continue
            if (actionableNode.width <= 0 || actionableNode.height <= 0) continue

            val clampedX = actionableNode.centerX.coerceIn(0, screenWidth - 1)
            val clampedY = actionableNode.centerY.coerceIn(0, screenHeight - 1)

            // Reject fully off-screen nodes.
            if (actionableNode.right <= 0 || actionableNode.bottom <= 0 ||
                actionableNode.left >= screenWidth || actionableNode.top >= screenHeight
            ) {
                continue
            }

            val rawLabel = pickBestLabel(node, actionableNode)
            val viewIdHint = node.viewId.substringAfterLast('/').ifBlank {
                actionableNode.viewId.substringAfterLast('/')
            }
            val cleanLabel = rawLabel.ifBlank { viewIdHint }.trim()
            if (cleanLabel.isBlank() && !actionableNode.isEditable && !actionableNode.isScrollable) {
                continue
            }

            // Deduplicate identical bounding box + label entries.
            val dedupKey = "$clampedX:$clampedY:${cleanLabel.lowercase()}"
            if (!seenKeys.add(dedupKey)) continue

            val role = inferRole(actionableNode, viewIdHint)
            val normalizedLabel = normalizeSynonyms(cleanLabel)

            indexed.add(
                PerceptionElement(
                    id = nextId++,
                    role = role,
                    label = normalizedLabel.ifBlank { cleanLabel },
                    rawLabel = cleanLabel,
                    centerX = clampedX,
                    centerY = clampedY,
                    left = actionableNode.left.coerceIn(0, screenWidth),
                    top = actionableNode.top.coerceIn(0, screenHeight),
                    right = actionableNode.right.coerceIn(0, screenWidth),
                    bottom = actionableNode.bottom.coerceIn(0, screenHeight),
                    rowContext = node.rowContext.ifBlank { actionableNode.rowContext }.trim(),
                    viewIdHint = viewIdHint,
                    isClickable = actionableNode.isClickable,
                    isEditable = actionableNode.isEditable,
                    isChecked = actionableNode.isChecked,
                    isScrollable = actionableNode.isScrollable
                )
            )
        }

        return ScreenPerceptionSnapshot(
            timestampMs = timestampMs,
            packageName = packageName,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            elements = indexed,
            isSensitiveScreen = false
        ).also { lastSnapshot = it }
    }

    /**
     * Resolves a target by:
     * 1. Exact `targetId` (Set-of-Mark ID)
     * 2. Label/synonym + rowContext + ordinal + spatial scoring
     * 3. Returns `ambiguous = true` when 2+ identical candidates tie without a disambiguator.
     */
    fun resolveTarget(
        snapshot: ScreenPerceptionSnapshot,
        targetId: Int? = null,
        query: String = "",
        currentCursorX: Int = snapshot.screenWidth / 2,
        currentCursorY: Int = snapshot.screenHeight / 2
    ): TargetResolutionResult {
        if (snapshot.isSensitiveScreen) {
            return TargetResolutionResult(reason = "sensitive_screen_blocked")
        }

        if (targetId != null) {
            val hit = snapshot.findById(targetId)
            return if (hit != null) {
                TargetResolutionResult(resolved = hit, reason = "exact_target_id")
            } else {
                TargetResolutionResult(reason = "target_id_not_found")
            }
        }

        val q = query.trim().lowercase()
        if (q.isBlank()) {
            return TargetResolutionResult(reason = "empty_query")
        }

        val ordinalIndex = parseOrdinalIndex(q)
        val spatialHint = parseSpatialHint(q)
        val normalizedQuery = normalizeSynonyms(stripDisambiguators(q))

        val matches = snapshot.elements.filter { el ->
            val elText = "${el.label} ${el.rawLabel} ${el.viewIdHint} ${el.rowContext}".lowercase()
            normalizedQuery.isNotBlank() && (
                elText.contains(normalizedQuery) ||
                    el.label.lowercase().contains(normalizedQuery) ||
                    normalizedQuery.contains(el.label.lowercase()) && el.label.length >= 3
                )
        }

        if (matches.isEmpty()) {
            return TargetResolutionResult(reason = "target_not_found")
        }
        if (matches.size == 1) {
            return TargetResolutionResult(resolved = matches.first(), reason = "unique_match")
        }

        // Order top-to-bottom, left-to-right for natural ordinal selection.
        val readingOrder = matches.sortedWith(compareBy<PerceptionElement>({ it.centerY / 48 }, { it.centerX }))

        if (ordinalIndex != null) {
            val resolvedIndex = if (ordinalIndex == ORDINAL_LAST) readingOrder.lastIndex else ordinalIndex
            if (resolvedIndex in readingOrder.indices) {
                return TargetResolutionResult(
                    resolved = readingOrder[resolvedIndex],
                    reason = "ordinal_match"
                )
            }
        }

        val scored = readingOrder.map { el ->
            var score = 0
            val ctxLower = el.rowContext.lowercase()
            if (normalizedQuery.isNotBlank() && el.label.lowercase() == normalizedQuery) score += 20
            if (ctxLower.isNotBlank() && q.contains(ctxLower)) score += 35

            when (spatialHint) {
                "top" -> score += if (el.centerY < snapshot.screenHeight / 3) 25 else 0
                "bottom" -> score += if (el.centerY > (snapshot.screenHeight * 2) / 3) 25 else 0
                "left" -> score += if (el.centerX < snapshot.screenWidth / 2) 20 else 0
                "right" -> score += if (el.centerX >= snapshot.screenWidth / 2) 20 else 0
                "middle" -> score += if (abs(el.centerY - snapshot.screenHeight / 2) < snapshot.screenHeight / 5) 20 else 0
            }

            if (el.isClickable) score += 5
            el to score
        }.sortedByDescending { it.second }

        val topScore = scored.first().second
        val tied = scored.filter { it.second == topScore }.map { it.first }

        if (tied.size == 1) {
            return TargetResolutionResult(resolved = tied.first(), reason = "scored_unique_winner")
        }

        // Only break ties by proximity if no identical-role tie exists without context.
        val allSameLabel = tied.map { it.label.lowercase() }.distinct().size == 1
        if (allSameLabel && ordinalIndex == null && spatialHint == null) {
            return TargetResolutionResult(
                ambiguous = true,
                candidates = tied.take(5),
                reason = "ambiguous_duplicate_candidates"
            )
        }

        val nearest = tied.minByOrNull { el ->
            val dx = (el.centerX - currentCursorX).toLong()
            val dy = (el.centerY - currentCursorY).toLong()
            dx * dx + dy * dy
        }
        return TargetResolutionResult(resolved = nearest, reason = "proximity_tie_break")
    }

    private fun resolveClickableTarget(
        node: RawUiNode,
        screenWidth: Int,
        screenHeight: Int
    ): RawUiNode? {
        if (node.isClickable || node.isEditable || node.isScrollable) return node
        val maxArea = screenWidth.toLong() * screenHeight.toLong()
        for (i in 0 until minOf(node.parentChain.size, maxAncestorClimbDepth)) {
            val ancestor = node.parentChain[i]
            val area = ancestor.width.toLong() * ancestor.height.toLong()
            val isFullScreenRoot = maxArea > 0 && area >= (maxArea * 9L) / 10L
            if ((ancestor.isClickable || ancestor.isEditable) && !isFullScreenRoot && ancestor.isVisible) {
                return ancestor
            }
        }
        return null
    }

    private fun pickBestLabel(child: RawUiNode, actionable: RawUiNode): String {
        return listOf(
            child.text,
            child.contentDescription,
            actionable.text,
            actionable.contentDescription
        ).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    }

    private fun inferRole(node: RawUiNode, viewIdHint: String): PerceptionElementRole {
        val idLower = viewIdHint.lowercase()
        return when {
            node.isEditable || node.className.contains("EditText", ignoreCase = true) -> PerceptionElementRole.INPUT
            idLower.contains("switch") || idLower.contains("toggle") || node.className.contains("Switch", ignoreCase = true) -> PerceptionElementRole.SWITCH
            idLower.contains("tab") -> PerceptionElementRole.TAB
            idLower.contains("search") || idLower.contains("icon") || idLower.contains("more") -> PerceptionElementRole.ICON
            node.isClickable -> PerceptionElementRole.BUTTON
            node.isScrollable -> PerceptionElementRole.SCROLL
            else -> PerceptionElementRole.TEXT
        }
    }

    internal fun normalizeSynonyms(raw: String): String {
        val lower = raw.trim().lowercase()
        return when {
            lower in SEARCH_SYNONYMS -> "search"
            lower in PLAY_SYNONYMS -> "play"
            lower in PAUSE_SYNONYMS -> "pause"
            lower in SKIP_SYNONYMS -> "skip"
            lower in MORE_SYNONYMS -> "more options"
            lower in SEND_SYNONYMS -> "send"
            else -> lower
        }
    }

    private fun parseOrdinalIndex(query: String): Int? = when {
        Regex("\\b(first|1st|pehla|pehle|ek)\\b").containsMatchIn(query) -> 0
        Regex("\\b(second|2nd|doosra|dusra|do)\\b").containsMatchIn(query) -> 1
        Regex("\\b(third|3rd|teesra|tisra|teen)\\b").containsMatchIn(query) -> 2
        Regex("\\b(fourth|4th|chautha)\\b").containsMatchIn(query) -> 3
        Regex("\\b(last|aakhri|akhiri|final)\\b").containsMatchIn(query) -> ORDINAL_LAST
        else -> null
    }

    private fun parseSpatialHint(query: String): String? = when {
        Regex("\\b(top|upper|upar)\\b").containsMatchIn(query) -> "top"
        Regex("\\b(bottom|lower|neeche|niche)\\b").containsMatchIn(query) -> "bottom"
        Regex("\\b(left|baaye|bayein)\\b").containsMatchIn(query) -> "left"
        Regex("\\b(right|daaye|dayein)\\b").containsMatchIn(query) -> "right"
        Regex("\\b(middle|center|beech)\\b").containsMatchIn(query) -> "middle"
        else -> null
    }

    private fun stripDisambiguators(query: String): String {
        return query
            .replace(Regex("\\b(first|1st|second|2nd|third|3rd|fourth|4th|last|pehla|doosra|dusra|teesra|aakhri|top|bottom|left|right|upper|lower|middle|center|upar|neeche|niche|click|tap|dabao|karo|par|pe|dot|dots|icon|button|wala|wali)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    companion object {
        const val DEFAULT_MAX_ELEMENTS = 45
        const val DEFAULT_REFRESH_THROTTLE_MS = 280L
        const val DEFAULT_MAX_ANCESTOR_CLIMB = 4
        private const val ORDINAL_LAST = -99

        private val SEARCH_SYNONYMS = setOf("search", "search youtube", "खोजें", "सर्च", "khojo", "khoj")
        private val PLAY_SYNONYMS = setOf("play", "play video", "चलाएं", "chalao")
        private val PAUSE_SYNONYMS = setOf("pause", "pause video", "रोकें", "roko")
        private val SKIP_SYNONYMS = setOf("skip", "skip ad", "skip ads", "विज्ञापन छोड़ें", "ad skip")
        private val MORE_SYNONYMS = setOf("more", "more options", "menu", "three dots", "overflow")
        private val SEND_SYNONYMS = setOf("send", "भेजें", "bhejo")
    }
}
