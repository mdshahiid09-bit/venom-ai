package com.venomai.free.media

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class DefaultMusicApp(
    val id: String,
    val label: String,
    val packageName: String,
    val webSearchPrefix: String
) {
    YT_MUSIC(
        id = "yt_music",
        label = "YT Music",
        packageName = "com.google.android.apps.youtube.music",
        webSearchPrefix = "https://music.youtube.com/search?q="
    ),
    SPOTIFY(
        id = "spotify",
        label = "Spotify",
        packageName = "com.spotify.music",
        webSearchPrefix = "https://open.spotify.com/search/"
    ),
    YOUTUBE(
        id = "youtube",
        label = "YouTube",
        packageName = "com.google.android.youtube",
        webSearchPrefix = "https://www.youtube.com/results?search_query="
    );

    companion object {
        fun fromId(id: String?): DefaultMusicApp =
            entries.firstOrNull { it.id == id } ?: YT_MUSIC
    }
}

data class MusicYouTubeConfig(
    val defaultMusicApp: DefaultMusicApp = DefaultMusicApp.YT_MUSIC,
    val favouriteSong: String = "",
    val youtubeChannelHandle: String = "",
    val youtubeDataApiKey: String = ""
)

data class YouTubeChannelStats(
    val title: String,
    val handle: String,
    val subscriberCount: String,
    val viewCount: String,
    val videoCount: String,
    val latestVideoTitle: String? = null
)

class MusicYouTubeStore(context: Context) {
    private val prefs = try {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Throwable) {
        runCatching { context.applicationContext.deleteSharedPreferences(PREFS_NAME) }
        context.applicationContext.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
    }

    fun load(): MusicYouTubeConfig = MusicYouTubeConfig(
        defaultMusicApp = DefaultMusicApp.fromId(prefs.getString(KEY_MUSIC_APP, null)),
        favouriteSong = prefs.getString(KEY_FAV_SONG, "") ?: "",
        youtubeChannelHandle = prefs.getString(KEY_YT_HANDLE, "") ?: "",
        youtubeDataApiKey = prefs.getString(KEY_YT_API_KEY, "") ?: ""
    )

    fun save(config: MusicYouTubeConfig) {
        prefs.edit()
            .putString(KEY_MUSIC_APP, config.defaultMusicApp.id)
            .putString(KEY_FAV_SONG, config.favouriteSong.trim())
            .putString(KEY_YT_HANDLE, config.youtubeChannelHandle.trim())
            .putString(KEY_YT_API_KEY, config.youtubeDataApiKey.trim())
            .apply()
    }

    fun buildAiContextBlock(context: Context): String {
        val cfg = load()
        val isInstalled = MusicPlayerLauncher.isAppInstalled(context, cfg.defaultMusicApp)
        return buildString {
            appendLine("=== [MUSIC & YOUTUBE USER PREFERENCES — LIVE VERIFIED] ===")
            appendLine("Selected Default Music App: ${cfg.defaultMusicApp.label} (Installed on phone: ${if (isInstalled) "YES" else "NO — NOT INSTALLED"})")
            if (cfg.favouriteSong.isNotBlank()) {
                appendLine("Saved Favourite Song: \"${cfg.favouriteSong}\"")
            } else {
                appendLine("Saved Favourite Song: NOT SET YET")
            }
            if (cfg.youtubeChannelHandle.isNotBlank()) {
                appendLine("Saved YouTube Channel Handle: ${cfg.youtubeChannelHandle}")
            }
            appendLine("STRICT MUSIC RULES:")
            appendLine("1. If the user asks what their favourite song is, answer directly with the Saved Favourite Song above.")
            appendLine("2. ONLY trigger music playback when the user explicitly names a song or asks to play their favourite song.")
            appendLine("3. Music MUST play strictly in the Selected Default Music App (${cfg.defaultMusicApp.label}). If that app is NOT installed, DO NOT open a web browser — honestly tell the user that ${cfg.defaultMusicApp.label} is not installed on their phone.")
        }.trim()
    }

    companion object {
        private const val PREFS_NAME = "venom_music_youtube_secure_prefs"
        private const val KEY_MUSIC_APP = "default_music_app"
        private const val KEY_FAV_SONG = "favourite_song"
        private const val KEY_YT_HANDLE = "youtube_handle"
        private const val KEY_YT_API_KEY = "youtube_api_key"
    }
}

object MusicVoiceTriggerParser {
    private val FAV_SONG_REGEX = Regex(
        pattern = """(?i)(?:(?:mera|my|apna)\s+(?:favo(?:u)?rite|fav|pasandida)\s+(?:gaana|song|music)|(?:play|chalao|bajao|laga\s*do|sunao)\s+(?:mera|my|apna)?\s*(?:favo(?:u)?rite|fav|pasandida)\s+(?:gaana|song|music)|(?:favo(?:u)?rite|fav|pasandida)\s+(?:gaana|song)\s+(?:play|chalao|bajao|laga\s*do|sunao))"""
    )

    fun isFavouriteSongCommand(transcript: String): Boolean =
        FAV_SONG_REGEX.containsMatchIn(transcript)
}

object MusicPlayerLauncher {
    fun isAppInstalled(context: Context, app: DefaultMusicApp): Boolean {
        return try {
            context.packageManager.getPackageInfo(app.packageName, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun playSong(context: Context, songQuery: String, app: DefaultMusicApp): Result<String> {
        val query = songQuery.trim()
        if (query.isEmpty()) {
            return Result.failure(IllegalArgumentException("Koi favourite song save nahi hai. Pehle Music & YouTube settings mein apna favourite song add karo."))
        }
        val pm = context.packageManager
        if (!isAppInstalled(context, app)) {
            return Result.failure(
                IllegalStateException("${app.label} app aapke phone mein install nahi hai. Pehle ${app.label} install karo ya Music & YouTube settings mein doosra app select karo.")
            )
        }

        // 1. Direct MediaStore search-and-play intent strictly targeted at selected app
        val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(app.packageName)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (playIntent.resolveActivity(pm) != null) {
            context.startActivity(playIntent)
            return Result.success("Playing \"$query\" on ${app.label}")
        }

        // 2. App-scoped ACTION_SEARCH intent
        val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage(app.packageName)
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (searchIntent.resolveActivity(pm) != null) {
            context.startActivity(searchIntent)
            return Result.success("Opened \"$query\" in ${app.label}")
        }

        // 3. App-scoped deep link strictly inside the selected app (never external browser)
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val appViewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("${app.webSearchPrefix}$encoded")).apply {
                setPackage(app.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (appViewIntent.resolveActivity(pm) != null) {
                context.startActivity(appViewIntent)
                Result.success("Opened \"$query\" in ${app.label}")
            } else {
                Result.failure(IllegalStateException("${app.label} app search intent handle nahi kar paa raha hai."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

object YouTubeDataApiClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchChannelStats(handleRaw: String, apiKeyRaw: String): Result<YouTubeChannelStats> =
        withContext(Dispatchers.IO) {
            val handle = handleRaw.trim().removePrefix("@")
            val apiKey = apiKeyRaw.trim()
            if (handle.isEmpty() || apiKey.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Enter both @yourchannel handle and YouTube Data API key."))
            }
            try {
                val encHandle = URLEncoder.encode(handle, "UTF-8")
                val encKey = URLEncoder.encode(apiKey, "UTF-8")
                val url = "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&forHandle=$encHandle&key=$encKey"
                val req = Request.Builder().url(url).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val errMsg = runCatching {
                            JSONObject(body).optJSONObject("error")?.optString("message")
                        }.getOrNull() ?: "HTTP ${resp.code}"
                        return@withContext Result.failure(IllegalStateException("YouTube API error: $errMsg"))
                    }
                    val root = JSONObject(body)
                    val items = root.optJSONArray("items")
                    if (items == null || items.length() == 0) {
                        return@withContext Result.failure(IllegalStateException("Channel @$handle not found."))
                    }
                    val ch = items.getJSONObject(0)
                    val channelId = ch.optString("id")
                    val snippet = ch.optJSONObject("snippet")
                    val stats = ch.optJSONObject("statistics")

                    var latestVideo: String? = null
                    if (channelId.isNotEmpty()) {
                        val vidUrl = "https://www.googleapis.com/youtube/v3/search?part=snippet&channelId=$channelId&order=date&maxResults=1&type=video&key=$encKey"
                        runCatching {
                            httpClient.newCall(Request.Builder().url(vidUrl).get().build()).execute().use { vr ->
                                if (vr.isSuccessful) {
                                    val vItems = JSONObject(vr.body?.string().orEmpty()).optJSONArray("items")
                                    if (vItems != null && vItems.length() > 0) {
                                        latestVideo = vItems.getJSONObject(0)
                                            .optJSONObject("snippet")
                                            ?.optString("title")
                                    }
                                }
                            }
                        }
                    }

                    Result.success(
                        YouTubeChannelStats(
                            title = snippet?.optString("title").orEmpty().ifEmpty { "@$handle" },
                            handle = "@$handle",
                            subscriberCount = stats?.optString("subscriberCount", "0") ?: "0",
                            viewCount = stats?.optString("viewCount", "0") ?: "0",
                            videoCount = stats?.optString("videoCount", "0") ?: "0",
                            latestVideoTitle = latestVideo
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
