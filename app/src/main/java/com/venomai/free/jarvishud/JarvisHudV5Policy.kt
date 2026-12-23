package com.venomai.free.jarvishud

import java.util.Locale

enum class JarvisHudV5Trigger(val toolName: String, val title: String) {
    DEEP_PHONE_SCAN("deep_phone_scan", "Deep Phone Scan"),
    WEB_SEARCH("web_search_tool", "Web Search"),
    EXACT_LOCATION("get_exact_location", "Exact Location")
}

data class DeepScanStageItem(
    val id: String,
    val label: String,
    val completed: Boolean = false,
    val hasWarning: Boolean = false,
    val detail: String = ""
)

data class CleanedHudWebSummary(
    val headline: String,
    val bullets: List<String>
)

/**
 * Pure-JVM policy for JARVIS Visual HUD V5:
 * - Strictly allows ONLY 3 floating HUD triggers in Wake Word & Assistant Mode:
 *   (1) Deep Phone Scan, (2) Web Search, (3) Exact Location.
 * - Cleans internal boilerplate lines from Web Search summaries.
 * - Deduplicates and filters 3-5 safe HTTPS gallery image URLs.
 * - Computes live checklist ticks and overall Health Score for Deep Phone Scan.
 */
object JarvisHudV5Policy {

    const val MIN_GALLERY_IMAGES = 3
    const val MAX_GALLERY_IMAGES = 5

    val DEFAULT_SCAN_STAGES: List<DeepScanStageItem> = listOf(
        DeepScanStageItem("storage", "Storage"),
        DeepScanStageItem("ram", "RAM"),
        DeepScanStageItem("battery", "Battery"),
        DeepScanStageItem("thermal", "Thermal"),
        DeepScanStageItem("junk", "Junk & Cache"),
        DeepScanStageItem("security", "Security & Permissions")
    )

    private val BLOCKED_IMAGE_SUBSTRINGS = listOf(
        "commons-logo",
        "wikimedia-button",
        "poweredby",
        "wiktionary",
        "favicon",
        "sprite",
        "pixel.gif",
        "blank.png",
        "placeholder",
        ".svg"
    )

    private val BOILERPLATE_PREFIXES = listOf(
        "web search logged",
        "search logged for",
        "tool executed",
        "status: ok",
        "grounding sources:",
        "internal note:"
    )

    fun resolveStrictTriggerForTool(toolName: String?): JarvisHudV5Trigger? {
        return when (toolName?.trim()?.lowercase(Locale.ROOT).orEmpty()) {
            "deep_phone_scan" -> JarvisHudV5Trigger.DEEP_PHONE_SCAN
            "web_search_tool" -> JarvisHudV5Trigger.WEB_SEARCH
            "get_exact_location" -> JarvisHudV5Trigger.EXACT_LOCATION
            else -> null
        }
    }

    fun isStrictV5Tool(toolName: String?): Boolean = resolveStrictTriggerForTool(toolName) != null

    fun resolveStrictTriggerForVoice(transcript: String?): JarvisHudV5Trigger? {
        val q = transcript?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (q.isBlank()) return null

        val scanMatch = q.contains("deep scan") ||
            q.contains("deeply scan") ||
            q.contains("phone scan") ||
            q.contains("scan report") ||
            q.contains("full scan")
        if (scanMatch) return JarvisHudV5Trigger.DEEP_PHONE_SCAN

        val locationMatch = q.contains("exact location") ||
            q.contains("my location") ||
            q.contains("where am i") ||
            q.contains("kahan hoon") ||
            q.contains("kaha hu") ||
            q.contains("meri location")
        if (locationMatch) return JarvisHudV5Trigger.EXACT_LOCATION

        val searchMatch = q.contains("search ") ||
            q.contains("google ") ||
            q.contains("kaun hai") ||
            q.contains("who is ") ||
            q.contains("prime minister") ||
            q.contains("latest news")
        if (searchMatch) return JarvisHudV5Trigger.WEB_SEARCH

        return null
    }

    fun normalizeHudGalleryUrls(
        rawUrls: List<String>,
        maxCount: Int = MAX_GALLERY_IMAGES
    ): List<String> {
        val limit = maxCount.coerceIn(1, MAX_GALLERY_IMAGES)
        val seen = linkedSetOf<String>()
        val result = mutableListOf<String>()
        for (raw in rawUrls) {
            val clean = raw.trim()
            if (!clean.startsWith("https://", ignoreCase = true)) continue
            val lower = clean.lowercase(Locale.ROOT)
            if (BLOCKED_IMAGE_SUBSTRINGS.any { lower.contains(it) }) continue
            val dedupKey = lower.substringBefore('?').substringBefore('#')
            if (!seen.add(dedupKey)) continue
            result.add(clean)
            if (result.size >= limit) break
        }
        return result
    }

    fun cleanWebSummaryForHud(
        rawSummary: String?,
        maxBullets: Int = 4
    ): CleanedHudWebSummary {
        if (rawSummary.isNullOrBlank()) {
            return CleanedHudWebSummary(headline = "", bullets = emptyList())
        }
        val cleanLines = rawSummary
            .replace("\r\n", "\n")
            .split('\n')
            .map { it.trim().removePrefix("###").removePrefix("##").removePrefix("#").trim() }
            .filter { it.isNotBlank() }
            .filterNot { line ->
                val low = line.lowercase(Locale.ROOT)
                BOILERPLATE_PREFIXES.any { low.startsWith(it) }
            }

        if (cleanLines.isEmpty()) {
            return CleanedHudWebSummary(headline = "", bullets = emptyList())
        }

        val bullets = mutableListOf<String>()
        var headline = ""
        for (line in cleanLines) {
            val isBullet = line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ")
            val stripped = line.removePrefix("- ").removePrefix("* ").removePrefix("• ").trim()
            if (stripped.isBlank()) continue
            if (headline.isEmpty() && !isBullet) {
                headline = stripped
            } else if (bullets.size < maxBullets.coerceAtLeast(1)) {
                bullets.add(stripped)
            }
        }
        if (headline.isEmpty() && bullets.isNotEmpty()) {
            headline = bullets.removeAt(0)
        }
        return CleanedHudWebSummary(headline = headline, bullets = bullets)
    }

    fun computeHealthScore(stages: List<DeepScanStageItem>): Int {
        if (stages.isEmpty()) return 0
        val completedCount = stages.count { it.completed }
        if (completedCount == 0) return 0
        val warningCount = stages.count { it.completed && it.hasWarning }
        val base = ((completedCount.toDouble() / stages.size.toDouble()) * 100.0).toInt()
        return (base - (warningCount * 8)).coerceIn(25, 100)
    }

    const val SMART_DISMISS_SETTLE_MS: Long = 1_800L
    const val SMART_DISMISS_MAX_HOLD_MS: Long = 60_000L

    /**
     * Dual-gate HUD lifecycle rule (PR 5.3):
     * Keep HUD visible while AI is still speaking OR while search/scan work is still active,
     * capped at [maxHoldMs] so a dropped callback can never strand the overlay on screen.
     */
    fun shouldHoldHudVisible(
        isAiSpeaking: Boolean,
        isWorkActive: Boolean,
        holdElapsedMs: Long,
        maxHoldMs: Long = SMART_DISMISS_MAX_HOLD_MS
    ): Boolean {
        if (holdElapsedMs >= maxHoldMs) return false
        return isAiSpeaking || isWorkActive
    }
}
