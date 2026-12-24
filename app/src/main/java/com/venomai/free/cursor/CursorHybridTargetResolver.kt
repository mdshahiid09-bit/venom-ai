package com.venomai.free.cursor

import java.util.Locale
import kotlin.math.hypot

/**
 * Pure-JVM Hybrid Target Resolver combining live Accessibility UI Tree nodes,
 * deterministic duplicate-icon/dot (⋮) disambiguation (ordinal, position, row context, proximity),
 * Screen Vision fallback coordinates, and unlabeled YouTube Search icon heuristic.
 */
object CursorHybridTargetResolver {

    private val searchSynonyms = listOf(
        "search", "khoj", "खोजें", "खोज", "सर्च", "find", "magnifying", "explore", "query"
    )
    private val searchViewIdTokens = listOf(
        "menu_item_search", "search_button", "search_icon", "search_box", "search_edit_text", "search_bar", "search_src_text"
    )
    private val menuDotSynonyms = listOf("more options", "more", "menu", "dots", "three dots", "options", "⋮", "overflow")

    private val ordinalRules: List<Pair<List<String>, Int>> = listOf(
        listOf("first", "1st", "pehla", "pehle", "pahla", "one") to 0,
        listOf("second", "2nd", "doosra", "dusra", "doosre", "two") to 1,
        listOf("third", "3rd", "teesra", "tisra", "teesre", "three") to 2,
        listOf("fourth", "4th", "chautha", "chauthe", "four") to 3,
        listOf("fifth", "5th", "panchva", "paanchva", "five") to 4,
        listOf("last", "aakhri", "aakhiri", "final", "end") to -1
    )

    private val cueStopWords = setOf(
        "first", "1st", "pehla", "pehle", "pahla", "second", "2nd", "doosra", "dusra", "doosre",
        "third", "3rd", "teesra", "tisra", "teesre", "fourth", "4th", "chautha", "last", "aakhri",
        "aakhiri", "top", "bottom", "left", "right", "upper", "lower", "middle", "center",
        "button", "icon", "par", "pe", "click", "tap", "karo", "wala", "wali", "wale", "the", "on", "in"
    )

    /**
     * Clamps any coordinate strictly inside safe screen bounds respecting system bars & orientation.
     */
    fun clampTargetToSafeBounds(
        point: CursorPoint,
        screenWidthPx: Int,
        screenHeightPx: Int,
        topInsetPx: Float = 28f,
        bottomInsetPx: Float = 36f,
        sideInsetPx: Float = 20f
    ): CursorPoint {
        val w = screenWidthPx.coerceAtLeast(100).toFloat()
        val h = screenHeightPx.coerceAtLeast(100).toFloat()
        val minX = sideInsetPx.coerceIn(0f, w * 0.2f)
        val maxX = (w - minX).coerceAtLeast(minX)
        val minY = topInsetPx.coerceIn(0f, h * 0.2f)
        val maxY = (h - bottomInsetPx.coerceIn(0f, h * 0.2f)).coerceAtLeast(minY)
        return CursorPoint(
            x = point.x.coerceIn(minX, maxX),
            y = point.y.coerceIn(minY, maxY)
        )
    }

    /**
     * Computes synchronized scroll drag endpoints inside safe screen bounds.
     */
    fun computeScrollSegment(
        direction: String,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): Pair<CursorPoint, CursorPoint> {
        val w = screenWidthPx.coerceAtLeast(100).toFloat()
        val h = screenHeightPx.coerceAtLeast(100).toFloat()
        val (rawStart, rawEnd) = when (direction.trim().lowercase(Locale.ROOT)) {
            "up" -> CursorPoint(w * 0.50f, h * 0.30f) to CursorPoint(w * 0.50f, h * 0.74f)
            "left" -> CursorPoint(w * 0.80f, h * 0.50f) to CursorPoint(w * 0.20f, h * 0.50f)
            "right" -> CursorPoint(w * 0.20f, h * 0.50f) to CursorPoint(w * 0.80f, h * 0.50f)
            else -> CursorPoint(w * 0.50f, h * 0.74f) to CursorPoint(w * 0.50f, h * 0.30f)
        }
        return clampTargetToSafeBounds(rawStart, screenWidthPx, screenHeightPx) to
            clampTargetToSafeBounds(rawEnd, screenWidthPx, screenHeightPx)
    }

    private fun parseOrdinalIndex(q: String): Int? {
        val tokens = q.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.toSet()
        for ((words, idx) in ordinalRules) {
            if (words.any { it in tokens }) return idx
        }
        return null
    }

    private fun extractSpatialCues(q: String): Set<String> {
        val tokens = q.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.toSet()
        val out = mutableSetOf<String>()
        if ("top" in tokens || "upper" in tokens || "upar" in tokens) out += "top"
        if ("bottom" in tokens || "lower" in tokens || "neeche" in tokens) out += "bottom"
        if ("left" in tokens || "baaye" in tokens) out += "left"
        if ("right" in tokens || "daaye" in tokens) out += "right"
        if ("middle" in tokens || "center" in tokens || "beech" in tokens) out += "middle"
        return out
    }

    private fun extractCoreTokens(q: String): List<String> =
        q.split(Regex("[^\\p{L}\\p{M}\\p{N}⋮]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in cueStopWords }

    private fun describeRegion(pt: CursorPoint, w: Int, h: Int): String {
        val v = when {
            pt.y < h * 0.34f -> "top"
            pt.y > h * 0.68f -> "bottom"
            else -> "middle"
        }
        val hz = when {
            pt.x < w * 0.34f -> "left"
            pt.x > w * 0.66f -> "right"
            else -> "center"
        }
        return "$v-$hz"
    }

    /**
     * Full detailed resolver with duplicate/identical icon & 3-dot disambiguation.
     * Never blindly clicks a random duplicate when no ordinal, position, or row context hint exists.
     */
    fun resolveTargetDetailed(
        query: String,
        nodes: List<CursorUiNodeInfo>,
        screenWidthPx: Int,
        screenHeightPx: Int,
        packageName: String = "",
        explicitPoint: CursorPoint? = null,
        visionFallbackPoint: CursorPoint? = null,
        currentCursor: CursorPoint? = null
    ): CursorResolutionResult {
        if (explicitPoint != null) {
            return CursorResolutionResult(
                target = CursorResolvedTarget(
                    point = clampTargetToSafeBounds(explicitPoint, screenWidthPx, screenHeightPx),
                    source = CursorTargetSource.EXPLICIT_COORDS,
                    label = query.ifBlank { "(${explicitPoint.x.toInt()}, ${explicitPoint.y.toInt()})" },
                    confidence = 1.0f
                )
            )
        }

        // Keep Hindi & Unicode tokens alongside ASCII so labels like "खोजें" / "सर्च" resolve cleanly
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        if (cleanQuery.isNotEmpty() && nodes.isNotEmpty()) {
            val ordinalIdx = parseOrdinalIndex(cleanQuery)
            val spatialCues = extractSpatialCues(cleanQuery)
            val coreTokens = extractCoreTokens(cleanQuery)
            val targetPhrase = coreTokens.joinToString(" ").ifBlank { cleanQuery }
            val isSearchQuery = searchSynonyms.any { cleanQuery.contains(it) }
            val isDotQuery = menuDotSynonyms.any { cleanQuery.contains(it) }

            val visibleNodes = nodes.filter { n ->
                n.isVisibleToUser &&
                    n.width > 0 && n.height > 0 &&
                    n.center.x in 0f..screenWidthPx.toFloat() &&
                    n.center.y in 0f..screenHeightPx.toFloat()
            }

            data class Scored(val node: CursorUiNodeInfo, val baseScore: Int, val contextScore: Int)

            val scored = mutableListOf<Scored>()
            for (n in visibleNodes) {
                val t = n.text.trim().lowercase(Locale.ROOT)
                val d = n.contentDescription.trim().lowercase(Locale.ROOT)
                val id = n.viewId.trim().lowercase(Locale.ROOT)
                val ctx = n.contextLabel.trim().lowercase(Locale.ROOT)
                val cls = n.className.trim().lowercase(Locale.ROOT)

                var base = 0
                when {
                    t == cleanQuery || d == cleanQuery -> base += 100
                    t == targetPhrase || d == targetPhrase -> base += 96
                    t.startsWith(targetPhrase) || d.startsWith(targetPhrase) -> base += 78
                    t.contains(targetPhrase) || d.contains(targetPhrase) -> base += 64
                    id.contains(targetPhrase.replace(" ", "_")) || id.contains(targetPhrase.replace(" ", "")) -> base += 58
                    isDotQuery && (
                        menuDotSynonyms.any { d.contains(it) || t.contains(it) || id.contains(it) }
                        ) -> base += 72
                    isSearchQuery && (
                        searchViewIdTokens.any { id.contains(it) }
                        ) -> base += 78
                    isSearchQuery && (
                        searchSynonyms.any { d.contains(it) || t.contains(it) || id.contains(it) } ||
                            (n.isEditable && id.contains("query"))
                        ) -> base += 64
                }
                if (base == 0) continue

                if (n.isClickable) base += 20
                if (isSearchQuery && cls.contains("image")) base += 8
                if (isSearchQuery && n.isEditable) base += 10
                if (n.area in 1..(screenWidthPx * screenHeightPx / 12)) base += 8

                var ctxScore = 0
                // Match nearby row/card context label for duplicate icons/dots (e.g. "Cricket Highlights")
                if (ctx.isNotEmpty()) {
                    val contextMatches = coreTokens.count { tok ->
                        tok.length >= 3 && tok !in menuDotSynonyms && ctx.contains(tok)
                    }
                    if (contextMatches > 0) ctxScore += contextMatches * 45
                }
                // Match spatial cues (top/bottom/left/right/middle)
                if (spatialCues.isNotEmpty()) {
                    if ("top" in spatialCues && n.center.y < screenHeightPx * 0.40f) ctxScore += 30
                    if ("bottom" in spatialCues && n.center.y > screenHeightPx * 0.60f) ctxScore += 30
                    if ("left" in spatialCues && n.center.x < screenWidthPx * 0.45f) ctxScore += 30
                    if ("right" in spatialCues && n.center.x > screenWidthPx * 0.55f) ctxScore += 30
                    if ("middle" in spatialCues && n.center.y in (screenHeightPx * 0.30f)..(screenHeightPx * 0.70f)) ctxScore += 25
                }

                scored.add(Scored(n, base, ctxScore))
            }

            if (scored.isNotEmpty()) {
                // Sort in natural reading order (top-to-bottom, left-to-right) for deterministic ordinal selection
                val readingOrder = scored.sortedWith(
                    compareBy<Scored> { (it.node.center.y / 60f).toInt() }.thenBy { it.node.center.x }
                )

                // 1) Explicit ordinal match ("first"/"second"/"third"/"last")
                if (ordinalIdx != null) {
                    val pickIdx = if (ordinalIdx == -1) readingOrder.lastIndex else ordinalIdx.coerceIn(0, readingOrder.lastIndex)
                    val picked = readingOrder[pickIdx].node
                    return CursorResolutionResult(
                        target = CursorResolvedTarget(
                            point = clampTargetToSafeBounds(picked.center, screenWidthPx, screenHeightPx),
                            source = CursorTargetSource.UI_TREE,
                            label = picked.contextLabel.ifBlank { picked.contentDescription.ifBlank { picked.text.ifBlank { query } } }.take(36),
                            confidence = 0.94f
                        ),
                        candidateCount = readingOrder.size
                    )
                }

                // 2) Rank by combined base + context + spatial score
                val ranked = readingOrder.sortedByDescending { it.baseScore + it.contextScore }
                val top = ranked.first()
                val topTotal = top.baseScore + top.contextScore
                val tiedTop = ranked.filter { (it.baseScore + it.contextScore) == topTotal }

                if (tiedTop.size > 1 && spatialCues.isEmpty() && top.contextScore == 0) {
                    // Prefer strictly unique proximity only if one is obviously right next to cursor? No — ask honestly on true ambiguous ties!
                    val hints = tiedTop.take(4).mapIndexed { idx, s ->
                        val ctxName = s.node.contextLabel.trim().take(24)
                        val region = describeRegion(s.node.center, screenWidthPx, screenHeightPx)
                        if (ctxName.isNotEmpty()) "#${idx + 1}: $ctxName ($region)" else "#${idx + 1}: $region"
                    }
                    return CursorResolutionResult(
                        target = null,
                        ambiguous = true,
                        candidateCount = tiedTop.size,
                        candidateHints = hints,
                        reason = "Screen par ${tiedTop.size} same items hain (${hints.joinToString(", ")}) — pehla, doosra ya teesra click karun?"
                    )
                }

                // Pick spatial/context winner (break tiny ties by proximity to current cursor if provided)
                val finalPick = if (tiedTop.size > 1 && currentCursor != null) {
                    tiedTop.minByOrNull { hypot(it.node.center.x - currentCursor.x, it.node.center.y - currentCursor.y) } ?: top
                } else {
                    top
                }
                val resolvedLabel = finalPick.node.contextLabel.ifBlank {
                    finalPick.node.contentDescription.ifBlank { finalPick.node.text.ifBlank { query } }
                }
                return CursorResolutionResult(
                    target = CursorResolvedTarget(
                        point = clampTargetToSafeBounds(finalPick.node.center, screenWidthPx, screenHeightPx),
                        source = CursorTargetSource.UI_TREE,
                        label = resolvedLabel.take(36),
                        confidence = (topTotal / 135f).coerceIn(0.45f, 0.99f)
                    ),
                    candidateCount = ranked.size
                )
            }
        }

        if (visionFallbackPoint != null) {
            return CursorResolutionResult(
                target = CursorResolvedTarget(
                    point = clampTargetToSafeBounds(visionFallbackPoint, screenWidthPx, screenHeightPx),
                    source = CursorTargetSource.VISION_FALLBACK,
                    label = query.ifBlank { "Vision Target" },
                    confidence = 0.78f
                )
            )
        }

        val pkgLower = packageName.lowercase(Locale.ROOT)
        if (cleanQuery.isNotEmpty() && searchSynonyms.any { cleanQuery.contains(it) } && pkgLower.contains("youtube")) {
            val pt = clampTargetToSafeBounds(
                CursorPoint(screenWidthPx * 0.80f, screenHeightPx * 0.068f),
                screenWidthPx,
                screenHeightPx
            )
            return CursorResolutionResult(
                target = CursorResolvedTarget(
                    point = pt,
                    source = CursorTargetSource.ICON_HEURISTIC,
                    label = "Search (YouTube icon)",
                    confidence = 0.68f
                )
            )
        }

        return CursorResolutionResult(target = null, ambiguous = false, candidateCount = 0)
    }

    /**
     * Convenience wrapper returning the unambiguous resolved target (or null when missing/ambiguous).
     */
    fun resolveTarget(
        query: String,
        nodes: List<CursorUiNodeInfo>,
        screenWidthPx: Int,
        screenHeightPx: Int,
        packageName: String = "",
        explicitPoint: CursorPoint? = null,
        visionFallbackPoint: CursorPoint? = null,
        currentCursor: CursorPoint? = null
    ): CursorResolvedTarget? = resolveTargetDetailed(
        query = query,
        nodes = nodes,
        screenWidthPx = screenWidthPx,
        screenHeightPx = screenHeightPx,
        packageName = packageName,
        explicitPoint = explicitPoint,
        visionFallbackPoint = visionFallbackPoint,
        currentCursor = currentCursor
    ).target
}
