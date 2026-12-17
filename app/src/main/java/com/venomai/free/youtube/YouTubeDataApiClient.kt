package com.venomai.free.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class YouTubeDataApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun parseErrorMessage(body: String, code: Int): String {
        val parsed = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return parsed?.takeIf { it.isNotBlank() } ?: "YouTube API error (HTTP $code)"
    }

    /**
     * Resolves a channel by @handle or UC... channel ID (1 quota unit)
     * and fetches up to 10 recent uploads + live video statistics (2 quota units).
     */
    suspend fun fetchChannelWithRecentVideos(
        apiKey: String,
        handleOrId: String,
        isOwnChannel: Boolean = false,
        previous: TrackedYouTubeChannel? = null
    ): Result<TrackedYouTubeChannel> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("YouTube Data API key is missing."))
        val normalized = YouTubeAutomationEngine.normalizeHandleOrId(handleOrId)
        if (normalized.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid channel handle or ID."))

        val queryParam = if (normalized.startsWith("UC") && normalized.length >= 20) {
            "id=${enc(normalized)}"
        } else {
            "forHandle=${enc(normalized.removePrefix("@"))}"
        }
        val url = "$BASE_URL/channels?part=snippet,statistics,contentDetails&$queryParam&key=${enc(cleanKey)}"
        val req = Request.Builder().url(url).get().build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseErrorMessage(body, resp.code))
                }
                val root = json.parseToJsonElement(body).jsonObject
                val items = root["items"]?.jsonArray.orEmpty()
                if (items.isEmpty()) {
                    throw IllegalStateException("Channel '$normalized' not found on YouTube.")
                }
                val chObj = items.first().jsonObject
                val channelId = chObj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val snippet = chObj["snippet"]?.jsonObject
                val stats = chObj["statistics"]?.jsonObject
                val uploadsId = chObj["contentDetails"]?.jsonObject
                    ?.get("relatedPlaylists")?.jsonObject
                    ?.get("uploads")?.jsonPrimitive?.contentOrNull.orEmpty()

                val title = snippet?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty()
                val customUrl = snippet?.get("customUrl")?.jsonPrimitive?.contentOrNull.orEmpty()
                val subs = stats?.get("subscriberCount")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                val views = stats?.get("viewCount")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                val videos = stats?.get("videoCount")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L

                val recent = if (uploadsId.isNotBlank()) {
                    fetchRecentVideosFromUploads(cleanKey, uploadsId, maxResults = 10).getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val latestVid = recent.firstOrNull()

                TrackedYouTubeChannel(
                    channelId = channelId,
                    handle = customUrl.ifBlank { normalized },
                    title = title.ifBlank { normalized },
                    uploadsPlaylistId = uploadsId,
                    subscriberCount = subs,
                    viewCount = views,
                    videoCount = videos,
                    previousSubCount = previous?.subscriberCount ?: subs,
                    previousViewCount = previous?.viewCount ?: views,
                    lastKnownVideoId = latestVid?.videoId ?: previous?.lastKnownVideoId.orEmpty(),
                    lastKnownVideoTitle = latestVid?.title ?: previous?.lastKnownVideoTitle.orEmpty(),
                    lastKnownVideoPublishedAt = latestVid?.publishedAt ?: previous?.lastKnownVideoPublishedAt.orEmpty(),
                    isOwnChannel = isOwnChannel || (previous?.isOwnChannel == true),
                    lastCheckedAtMs = System.currentTimeMillis(),
                    recentVideos = recent
                )
            }
        }
    }

    /**
     * Fetches up to [maxResults] recent videos using uploads playlist (1 unit) + videos.list stats (1 unit).
     */
    suspend fun fetchRecentVideosFromUploads(
        apiKey: String,
        uploadsPlaylistId: String,
        maxResults: Int = 10
    ): Result<List<YouTubeVideoSummary>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val plUrl = "$BASE_URL/playlistItems?part=snippet,contentDetails&playlistId=${enc(uploadsPlaylistId)}&maxResults=${maxResults.coerceIn(1, 20)}&key=${enc(cleanKey)}"
        runCatching {
            val videoIds = mutableListOf<String>()
            val fallbackTitles = mutableMapOf<String, Pair<String, String>>()
            httpClient.newCall(Request.Builder().url(plUrl).get().build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseErrorMessage(body, resp.code))
                val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty()
                for (el in items) {
                    val obj = el.jsonObject
                    val vid = obj["contentDetails"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val sn = obj["snippet"]?.jsonObject
                    val title = sn?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val pub = sn?.get("publishedAt")?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (vid.isNotBlank()) {
                        videoIds.add(vid)
                        fallbackTitles[vid] = title to pub
                    }
                }
            }
            if (videoIds.isEmpty()) return@runCatching emptyList()

            val statsUrl = "$BASE_URL/videos?part=snippet,statistics&id=${enc(videoIds.joinToString(","))}&key=${enc(cleanKey)}"
            httpClient.newCall(Request.Builder().url(statsUrl).get().build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseErrorMessage(body, resp.code))
                val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty()
                items.mapNotNull { el ->
                    val obj = el.jsonObject
                    val vid = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (vid.isBlank()) return@mapNotNull null
                    val sn = obj["snippet"]?.jsonObject
                    val st = obj["statistics"]?.jsonObject
                    val tags = (sn?.get("tags") as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { t -> t.isNotEmpty() } }
                        .orEmpty()
                    YouTubeVideoSummary(
                        videoId = vid,
                        title = sn?.get("title")?.jsonPrimitive?.contentOrNull ?: fallbackTitles[vid]?.first.orEmpty(),
                        publishedAt = sn?.get("publishedAt")?.jsonPrimitive?.contentOrNull ?: fallbackTitles[vid]?.second.orEmpty(),
                        viewCount = st?.get("viewCount")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                        likeCount = st?.get("likeCount")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                        commentCount = st?.get("commentCount")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                        tags = tags,
                        description = sn?.get("description")?.jsonPrimitive?.contentOrNull.orEmpty().take(600)
                    )
                }
            }
        }
    }

    /**
     * Reads latest top-level comments on [videoId] (1 quota unit).
     */
    suspend fun fetchVideoComments(
        apiKey: String,
        videoId: String,
        videoTitle: String = "",
        maxResults: Int = 15
    ): Result<List<YouTubeCommentItem>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("YouTube Data API key is missing."))
        val url = "$BASE_URL/commentThreads?part=snippet&videoId=${enc(videoId.trim())}&order=time&textFormat=plainText&maxResults=${maxResults.coerceIn(1, 25)}&key=${enc(cleanKey)}"
        runCatching {
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseErrorMessage(body, resp.code))
                val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty()
                items.mapNotNull { el ->
                    val threadObj = el.jsonObject
                    val topComment = threadObj["snippet"]?.jsonObject?.get("topLevelComment")?.jsonObject ?: return@mapNotNull null
                    val commentId = topComment["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val cSnip = topComment["snippet"]?.jsonObject ?: return@mapNotNull null
                    if (commentId.isBlank()) return@mapNotNull null
                    YouTubeCommentItem(
                        commentId = commentId,
                        videoId = videoId,
                        videoTitle = videoTitle,
                        authorName = cSnip["authorDisplayName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        text = cSnip["textDisplay"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        likeCount = cSnip["likeCount"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                        publishedAt = cSnip["publishedAt"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                }
            }
        }
    }

    /**
     * Posts a real reply to [parentCommentId] via YouTube Data API v3 OAuth Bearer token (50 quota units).
     */
    suspend fun postCommentReply(
        oauthAccessToken: String,
        parentCommentId: String,
        replyText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val token = oauthAccessToken.trim()
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("YouTube OAuth access token is required to post comment replies."))
        val cleanReply = replyText.trim()
        if (cleanReply.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Reply text cannot be empty."))

        val payload = buildJsonObject {
            put("snippet", buildJsonObject {
                put("parentId", parentCommentId.trim())
                put("textOriginal", cleanReply)
            })
        }.toString()

        val req = Request.Builder()
            .url("$BASE_URL/comments?part=snippet")
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseErrorMessage(body, resp.code))
                val root = json.parseToJsonElement(body).jsonObject
                root["id"]?.jsonPrimitive?.contentOrNull ?: parentCommentId
            }
        }
    }

    /**
     * Updates video title, description, and tags via YouTube Data API v3 OAuth Bearer token (50 quota units).
     */
    suspend fun updateVideoMetadata(
        oauthAccessToken: String,
        videoId: String,
        title: String,
        description: String,
        tags: List<String>,
        categoryId: String = "22"
    ): Result<String> = withContext(Dispatchers.IO) {
        val token = oauthAccessToken.trim()
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("YouTube OAuth access token is required to update video metadata."))

        val payload = buildJsonObject {
            put("id", videoId.trim())
            put("snippet", buildJsonObject {
                put("title", title.trim().take(100))
                put("description", description.trim().take(5000))
                put("categoryId", categoryId.ifBlank { "22" })
                if (tags.isNotEmpty()) {
                    put("tags", buildJsonArray {
                        tags.map { it.trim() }.filter { it.isNotEmpty() }.take(30).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                }
            })
        }.toString()

        val req = Request.Builder()
            .url("$BASE_URL/videos?part=snippet")
            .header("Authorization", "Bearer $token")
            .put(payload.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseErrorMessage(body, resp.code))
                videoId.trim()
            }
        }
    }

    companion object {
        private const val BASE_URL = "https://www.googleapis.com/youtube/v3"
    }
}
