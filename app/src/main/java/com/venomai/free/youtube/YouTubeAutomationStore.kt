package com.venomai.free.youtube

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

class YouTubeAutomationStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            appContext.getSharedPreferences(SECURE_PREFS_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    fun loadApiKey(): String = securePrefs.getString(KEY_YT_API_KEY, "").orEmpty().trim()

    fun saveApiKey(apiKey: String) {
        securePrefs.edit().putString(KEY_YT_API_KEY, apiKey.trim()).apply()
    }

    fun clearApiKey() {
        securePrefs.edit().remove(KEY_YT_API_KEY).apply()
    }

    fun loadOAuthToken(): String = securePrefs.getString(KEY_YT_OAUTH_TOKEN, "").orEmpty().trim()

    fun saveOAuthToken(token: String) {
        securePrefs.edit().putString(KEY_YT_OAUTH_TOKEN, token.trim()).apply()
    }

    fun clearOAuthToken() {
        securePrefs.edit().remove(KEY_YT_OAUTH_TOKEN).apply()
    }

    fun loadConfig(): YouTubeAutomationConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return YouTubeAutomationConfig()
        return runCatching { json.decodeFromString<YouTubeAutomationConfig>(raw) }
            .getOrDefault(YouTubeAutomationConfig())
    }

    fun saveConfig(config: YouTubeAutomationConfig) {
        prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
    }

    fun recordQuotaUnits(units: Int) {
        val today = LocalDate.now().toString()
        val cur = loadConfig()
        val updated = if (cur.quotaDate == today) {
            cur.copy(dailyQuotaEstimate = (cur.dailyQuotaEstimate + units).coerceAtLeast(0))
        } else {
            cur.copy(quotaDate = today, dailyQuotaEstimate = units.coerceAtLeast(0))
        }
        saveConfig(updated)
    }

    fun loadTrackedChannels(): List<TrackedYouTubeChannel> {
        val raw = prefs.getString(KEY_CHANNELS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<TrackedYouTubeChannel>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveTrackedChannels(channels: List<TrackedYouTubeChannel>) {
        prefs.edit()
            .putString(KEY_CHANNELS, json.encodeToString(channels.take(YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS)))
            .apply()
    }

    fun loadRecentComments(): List<YouTubeCommentItem> {
        val raw = prefs.getString(KEY_COMMENTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<YouTubeCommentItem>>(raw) }
            .getOrDefault(emptyList())
    }

    fun setOwnChannel(channelId: String): TrackedYouTubeChannel? {
        val current = loadTrackedChannels()
        var chosen: TrackedYouTubeChannel? = null
        val updated = current.map { ch ->
            val isOwn = ch.channelId == channelId
            if (isOwn) chosen = ch.copy(isOwnChannel = true)
            ch.copy(isOwnChannel = isOwn)
        }.sortedByDescending { it.isOwnChannel }
        saveTrackedChannels(updated)
        chosen?.let {
            saveConfig(loadConfig().copy(ownChannelHandle = it.handle.ifBlank { it.channelId }))
        }
        return chosen
    }

    fun saveRecentComments(comments: List<YouTubeCommentItem>) {
        prefs.edit().putString(KEY_COMMENTS, json.encodeToString(comments.take(30))).apply()
    }

    fun upsertDraftCommentReply(
        commentId: String,
        videoId: String,
        replyText: String,
        selectedForBatch: Boolean = true
    ): YouTubeCommentItem {
        val current = loadRecentComments()
        val existing = current.firstOrNull { it.commentId == commentId }
        val updatedItem = existing?.copy(
            draftReply = replyText.trim(),
            selectedForBatch = selectedForBatch
        ) ?: YouTubeCommentItem(
            commentId = commentId.ifBlank { "draft_${System.currentTimeMillis()}" },
            videoId = videoId,
            authorName = "Queued Draft",
            text = "",
            draftReply = replyText.trim(),
            selectedForBatch = selectedForBatch
        )
        val merged = (listOf(updatedItem) + current.filterNot { it.commentId == updatedItem.commentId }).take(30)
        saveRecentComments(merged)
        return updatedItem
    }

    fun loadMonitorEvents(): List<YouTubeMonitorEvent> {
        val raw = prefs.getString(KEY_EVENTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<YouTubeMonitorEvent>>(raw) }
            .getOrDefault(emptyList())
    }

    fun appendMonitorEvents(newEvents: List<YouTubeMonitorEvent>) {
        if (newEvents.isEmpty()) return
        val existing = loadMonitorEvents()
        val merged = (newEvents + existing)
            .distinctBy { it.id }
            .sortedByDescending { it.timestampMs }
            .take(50)
        prefs.edit().putString(KEY_EVENTS, json.encodeToString(merged)).apply()
    }

    fun buildState(isBusy: Boolean = false, statusMessage: String = ""): YouTubeAutomationState {
        val apiKey = loadApiKey()
        val oauth = loadOAuthToken()
        return YouTubeAutomationState(
            config = loadConfig(),
            hasApiKey = apiKey.isNotBlank(),
            apiKeyMasked = YouTubeAutomationEngine.maskSecret(apiKey),
            hasOAuthToken = oauth.isNotBlank(),
            trackedChannels = loadTrackedChannels(),
            recentComments = loadRecentComments(),
            monitorEvents = loadMonitorEvents(),
            isBusy = isBusy,
            statusMessage = statusMessage
        )
    }

    companion object {
        private const val PREFS_NAME = "venom_youtube_automation_prefs"
        private const val SECURE_PREFS_NAME = "venom_youtube_secure_prefs"
        private const val SECURE_PREFS_FALLBACK = "venom_youtube_secure_fallback"
        private const val KEY_YT_API_KEY = "yt_data_api_key"
        private const val KEY_YT_OAUTH_TOKEN = "yt_oauth_bearer_token"
        private const val KEY_CONFIG = "yt_config_json"
        private const val KEY_CHANNELS = "yt_tracked_channels_json"
        private const val KEY_COMMENTS = "yt_recent_comments_json"
        private const val KEY_EVENTS = "yt_monitor_events_json"
    }
}
