package com.venomai.free.youtube

import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.PlanTier
import java.util.Locale

object YouTubeAutomationEngine {

    const val MAX_WATCHLIST_CHANNELS: Int = 6 // 1 own channel + up to 5 competitor handles

    fun isPaidUnlocked(entitlements: PlanEntitlements): Boolean {
        return entitlements.isAdminUnlimited ||
            entitlements.allToolsAllowed ||
            entitlements.effectivePlan == PlanTier.PRO ||
            entitlements.effectivePlan == PlanTier.MAX
    }

    /**
     * Normalizes user input like "@MrBeast", "https://youtube.com/@MrBeast", or "UCxxxx"
     * into either a clean "@handle" or a raw "UC..." channel ID.
     */
    fun normalizeHandleOrId(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        val atIdx = s.indexOf('@')
        if (atIdx >= 0) {
            val after = s.substring(atIdx + 1)
                .substringBefore('/')
                .substringBefore('?')
                .trim()
            return if (after.isNotEmpty()) "@$after" else ""
        }
        if (s.contains("youtube.com/channel/", ignoreCase = true)) {
            val id = s.substringAfter("channel/").substringBefore('/').substringBefore('?').trim()
            return id
        }
        if (s.startsWith("UC") && s.length >= 20 && !s.contains(" ")) {
            return s
        }
        val clean = s.replace(Regex("[^A-Za-z0-9._-]"), "")
        return if (clean.isNotEmpty()) "@$clean" else ""
    }

    fun maskSecret(raw: String): String {
        val clean = raw.trim()
        if (clean.length <= 8) return if (clean.isEmpty()) "" else "****"
        return "${clean.take(4)}****${clean.takeLast(4)}"
    }

    fun formatCompactNumber(value: Long): String {
        val abs = kotlin.math.abs(value)
        return when {
            abs >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", value / 1_000_000_000.0)
            abs >= 1_000_000L -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
            abs >= 1_000L -> String.format(Locale.US, "%.1fK", value / 1_000.0)
            else -> value.toString()
        }
    }

    /**
     * Compares previous channel snapshot against fresh API data and emits real monitor events
     * for new video uploads, viral view spikes, and subscriber milestones.
     */
    fun detectMonitorEvents(
        previous: TrackedYouTubeChannel?,
        fresh: TrackedYouTubeChannel,
        nowMs: Long = System.currentTimeMillis()
    ): List<YouTubeMonitorEvent> {
        if (previous == null) return emptyList()
        val events = mutableListOf<YouTubeMonitorEvent>()

        // 1. New Video Upload
        if (fresh.lastKnownVideoId.isNotBlank() &&
            previous.lastKnownVideoId.isNotBlank() &&
            fresh.lastKnownVideoId != previous.lastKnownVideoId
        ) {
            events.add(
                YouTubeMonitorEvent(
                    id = "evt_up_${fresh.channelId}_${fresh.lastKnownVideoId}",
                    channelTitle = fresh.title.ifBlank { fresh.handle },
                    eventType = "NEW_UPLOAD",
                    message = "New video uploaded: ${fresh.lastKnownVideoTitle.ifBlank { fresh.lastKnownVideoId }}",
                    videoId = fresh.lastKnownVideoId,
                    timestampMs = nowMs
                )
            )
        }

        // 2. Viral Spike on any tracked recent video (>= +500 views AND >= +25% surge)
        val prevVideosById = previous.recentVideos.associateBy { it.videoId }
        for (vid in fresh.recentVideos) {
            val oldVid = prevVideosById[vid.videoId] ?: continue
            val delta = vid.viewCount - oldVid.viewCount
            val pct = if (oldVid.viewCount > 0L) (delta.toDouble() / oldVid.viewCount.toDouble()) else 0.0
            if (delta >= 500L && (oldVid.viewCount == 0L || pct >= 0.25)) {
                events.add(
                    YouTubeMonitorEvent(
                        id = "evt_spike_${vid.videoId}_$nowMs",
                        channelTitle = fresh.title.ifBlank { fresh.handle },
                        eventType = "VIRAL_SPIKE",
                        message = "Viral spike (+${formatCompactNumber(delta)} views) on '${vid.title}'",
                        videoId = vid.videoId,
                        timestampMs = nowMs
                    )
                )
                break
            }
        }

        // 3. Subscriber Milestone
        val milestones = listOf(100L, 500L, 1_000L, 5_000L, 10_000L, 50_000L, 100_000L, 500_000L, 1_000_000L)
        for (m in milestones) {
            if (previous.subscriberCount in 1 until m && fresh.subscriberCount >= m) {
                events.add(
                    YouTubeMonitorEvent(
                        id = "evt_mile_${fresh.channelId}_$m",
                        channelTitle = fresh.title.ifBlank { fresh.handle },
                        eventType = "MILESTONE",
                        message = "${fresh.title.ifBlank { fresh.handle }} crossed ${formatCompactNumber(m)} subscribers.",
                        videoId = "",
                        timestampMs = nowMs
                    )
                )
            }
        }

        return events
    }

    fun resolveDefaultTargetChannel(
        channels: List<TrackedYouTubeChannel>,
        configOwnHandle: String,
        requestedHandle: String
    ): String {
        val req = requestedHandle.trim()
        if (req.isNotEmpty()) return req
        channels.firstOrNull { it.isOwnChannel }?.let { own ->
            return own.handle.ifBlank { own.channelId }
        }
        if (configOwnHandle.isNotBlank()) return configOwnHandle.trim()
        return channels.firstOrNull()?.let { it.handle.ifBlank { it.channelId } }.orEmpty()
    }

    fun buildAiContextSummary(state: YouTubeAutomationState): String {
        if (!state.hasApiKey && state.trackedChannels.isEmpty()) return ""
        val ownChannel = state.trackedChannels.firstOrNull { it.isOwnChannel }
        val ownLine = ownChannel?.let {
            "${it.title.ifBlank { it.handle }} (${it.handle})"
        } ?: state.config.ownChannelHandle.ifBlank { "Not marked yet" }
        val channelsLine = if (state.trackedChannels.isEmpty()) {
            "No channels tracked yet."
        } else {
            state.trackedChannels.joinToString("; ") { ch ->
                val tag = if (ch.isOwnChannel) "[OWN] " else ""
                "$tag${ch.handle.ifBlank { ch.title }} (${formatCompactNumber(ch.subscriberCount)} subs, ${formatCompactNumber(ch.viewCount)} views)"
            }
        }
        return buildString {
            appendLine("[YOUTUBE_DATA_API_AUTOMATION]")
            appendLine("- API Key Configured: ${state.hasApiKey} | OAuth Write Connected: ${state.hasOAuthToken}")
            appendLine("- Default Own Channel: $ownLine")
            appendLine("- Tracked Channels (${state.trackedChannels.size}/$MAX_WATCHLIST_CHANNELS): $channelsLine")
            appendLine("- STRICT ROUTING: For ANY YouTube channel status, latest videos, comments, reply drafts/posts, SEO edits, watchlist, or monitor request, ALWAYS call youtube_automation_gateway directly and NEVER call read_screen_tool or blame Screen Vision being off.")
            appendLine("- WORKFLOW: Default commands target the Own Channel unless user names another handle. For reply_comment, call first with confirmed=false to save the draft to the review queue and read it aloud; ONLY call confirmed=true after user explicitly approves posting. Stay in voice/chat mode; call action=open_screen ONLY if user explicitly asks to open the YouTube Automation screen.")
        }.trim()
    }
}
