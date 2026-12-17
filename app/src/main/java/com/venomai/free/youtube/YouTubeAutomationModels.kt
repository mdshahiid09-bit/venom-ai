package com.venomai.free.youtube

import kotlinx.serialization.Serializable

@Serializable
data class YouTubeAutomationConfig(
    val enabled: Boolean = true,
    val autoMonitorEnabled: Boolean = false,
    val monitorIntervalMinutes: Int = 30,
    val confirmBeforeWrite: Boolean = true,
    val ownChannelHandle: String = "",
    val lastMonitorCheckMs: Long = 0L,
    val dailyQuotaEstimate: Int = 0,
    val quotaDate: String = ""
)

@Serializable
data class YouTubeVideoSummary(
    val videoId: String = "",
    val title: String = "",
    val publishedAt: String = "",
    val viewCount: Long = 0L,
    val likeCount: Long = 0L,
    val commentCount: Long = 0L,
    val tags: List<String> = emptyList(),
    val description: String = ""
)

@Serializable
data class TrackedYouTubeChannel(
    val channelId: String = "",
    val handle: String = "",
    val title: String = "",
    val uploadsPlaylistId: String = "",
    val subscriberCount: Long = 0L,
    val viewCount: Long = 0L,
    val videoCount: Long = 0L,
    val previousSubCount: Long = 0L,
    val previousViewCount: Long = 0L,
    val lastKnownVideoId: String = "",
    val lastKnownVideoTitle: String = "",
    val lastKnownVideoPublishedAt: String = "",
    val isOwnChannel: Boolean = false,
    val lastCheckedAtMs: Long = 0L,
    val recentVideos: List<YouTubeVideoSummary> = emptyList()
)

@Serializable
data class YouTubeCommentItem(
    val commentId: String = "",
    val videoId: String = "",
    val videoTitle: String = "",
    val authorName: String = "",
    val text: String = "",
    val likeCount: Long = 0L,
    val publishedAt: String = "",
    val draftReply: String = "",
    val selectedForBatch: Boolean = false,
    val replied: Boolean = false
)

@Serializable
data class YouTubeMonitorEvent(
    val id: String = "",
    val channelTitle: String = "",
    val eventType: String = "NEW_UPLOAD",
    val message: String = "",
    val videoId: String = "",
    val timestampMs: Long = 0L
)

data class YouTubeAutomationState(
    val config: YouTubeAutomationConfig = YouTubeAutomationConfig(),
    val hasApiKey: Boolean = false,
    val apiKeyMasked: String = "",
    val hasOAuthToken: Boolean = false,
    val trackedChannels: List<TrackedYouTubeChannel> = emptyList(),
    val recentComments: List<YouTubeCommentItem> = emptyList(),
    val monitorEvents: List<YouTubeMonitorEvent> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String = ""
)
