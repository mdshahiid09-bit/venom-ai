package com.venomai.free.cursor

import java.util.Locale

/**
 * Pure-JVM Hybrid Target Resolver combining live Accessibility UI Tree nodes AND
 * Screen Vision fallback coordinates / icon heuristics (e.g., unlabeled YouTube Search icon).
 */
object CursorHybridTargetResolver {

    private val searchSynonyms = listOf("search", "khoj", "find", "magnifying", "explore", "query")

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
            else -> CursorPoint(w * 0.50f, h * 0.74f) to CursorPoint(w * 0.50f, h * 0.30f) // down
        }
        return clampTargetToSafeBounds(rawStart, screenWidthPx, screenHeightPx) to
            clampTargetToSafeBounds(rawEnd, screenWidthPx, screenHeightPx)
    }

    /**
     * Resolves the exact click hotspot `(tx, ty)` combining:
     * 1) Explicit coordinates (if supplied)
     * 2) Live UI Tree (`text`, `contentDescription`, `viewId`, clickable bounds)
     * 3) Screen Vision fallback coordinates (when supplied)
     * 4) Icon heuristic for common unlabeled icons (e.g. YouTube top-right Search magnifying glass)
     */
    fun resolveTarget(
        query: String,
        nodes: List<CursorUiNodeInfo>,
        screenWidthPx: Int,
        screenHeightPx: Int,
        packageName: String = "",
        explicitPoint: CursorPoint? = null,
        visionFallbackPoint: CursorPoint? = null
    ): CursorResolvedTarget? {
        if (explicitPoint != null) {
            return CursorResolvedTarget(
                point = clampTargetToSafeBounds(explicitPoint, screenWidthPx, screenHeightPx),
                source = CursorTargetSource.EXPLICIT_COORDS,
                label = query.ifBlank { "(${explicitPoint.x.toInt()}, ${explicitPoint.y.toInt()})" },
                confidence = 1.0f
            )
        }

        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        if (cleanQuery.isNotEmpty() && nodes.isNotEmpty()) {
            val isSearchQuery = searchSynonyms.any { cleanQuery.contains(it) }
            val candidates = nodes.filter { n ->
                n.width > 0 && n.height > 0 &&
                    n.center.x in 0f..screenWidthPx.toFloat() &&
                    n.center.y in 0f..screenHeightPx.toFloat()
            }
            var bestNode: CursorUiNodeInfo? = null
            var bestScore = 0

            for (n in candidates) {
                val t = n.text.trim().lowercase(Locale.ROOT)
                val d = n.contentDescription.trim().lowercase(Locale.ROOT)
                val id = n.viewId.trim().lowercase(Locale.ROOT)
                val cls = n.className.trim().lowercase(Locale.ROOT)

                var score = 0
                when {
                    t == cleanQuery || d == cleanQuery -> score += 100
                    t.startsWith(cleanQuery) || d.startsWith(cleanQuery) -> score += 78
                    t.contains(cleanQuery) || d.contains(cleanQuery) -> score += 62
                    id.contains(cleanQuery.replace(" ", "_")) || id.contains(cleanQuery.replace(" ", "")) -> score += 58
                    isSearchQuery && (
                        searchSynonyms.any { d.contains(it) || t.contains(it) || id.contains(it) } ||
                            (n.isEditable && id.contains("query"))
                        ) -> score += 54
                }
                if (score == 0) continue

                if (n.isClickable) score += 20
                if (isSearchQuery && cls.contains("image")) score += 10
                if (isSearchQuery && n.isEditable) score += 12
                // Prefer compact, tightly-bounded controls over full-screen containers
                if (n.area in 1..(screenWidthPx * screenHeightPx / 12)) score += 8

                if (score > bestScore) {
                    bestScore = score
                    bestNode = n
                }
            }

            if (bestNode != null && bestScore >= 50) {
                val resolvedLabel = bestNode.contentDescription.ifBlank { bestNode.text }.ifBlank { query }
                return CursorResolvedTarget(
                    point = clampTargetToSafeBounds(bestNode.center, screenWidthPx, screenHeightPx),
                    source = CursorTargetSource.UI_TREE,
                    label = resolvedLabel.take(36),
                    confidence = (bestScore / 130f).coerceIn(0.45f, 0.99f)
                )
            }
        }

        // Vision fallback coordinate when UI tree lacks label / returns ambiguous nodes
        if (visionFallbackPoint != null) {
            return CursorResolvedTarget(
                point = clampTargetToSafeBounds(visionFallbackPoint, screenWidthPx, screenHeightPx),
                source = CursorTargetSource.VISION_FALLBACK,
                label = query.ifBlank { "Vision Target" },
                confidence = 0.78f
            )
        }

        // Safe icon heuristic for unlabeled YouTube top-bar search magnifying glass
        val pkgLower = packageName.lowercase(Locale.ROOT)
        if (cleanQuery.isNotEmpty() && searchSynonyms.any { cleanQuery.contains(it) } && pkgLower.contains("youtube")) {
            val pt = clampTargetToSafeBounds(
                CursorPoint(screenWidthPx * 0.80f, screenHeightPx * 0.068f),
                screenWidthPx,
                screenHeightPx
            )
            return CursorResolvedTarget(
                point = pt,
                source = CursorTargetSource.ICON_HEURISTIC,
                label = "Search (YouTube icon)",
                confidence = 0.68f
            )
        }

        return null
    }
}
