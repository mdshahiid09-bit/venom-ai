package com.venomai.free.jarvishud

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.LruCache
import androidx.core.content.ContextCompat
import com.venomai.free.data.model.ExactLocationCardState
import com.venomai.free.data.model.SearchSourceLink
import com.venomai.free.data.tools.ExactLocationResolver
import com.venomai.free.data.tools.VenomNotificationListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * 100% real system-service, sensor, notification, GPS, ping, and live Open-Meteo weather engine
 * backing the JARVIS Holographic HUD. Zero hardcoded mock values or dummy placeholders.
 */
object JarvisHudLiveDataEngine {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true }

    private val thumbnailCache = object : LruCache<String, Bitmap>(8) {}

    data class WebIntelMediaResult(
        val imageUrl: String = "",
        val resolvedTitle: String = "",
        val resolvedSummary: String = "",
        val resolvedUrl: String = "",
        val resolvedDomain: String = ""
    )

    /**
     * Reads real Battery %, Charging state, Battery Temperature (°C), and RAM usage (%) directly
     * from Android system APIs without fabricating values when unavailable.
     */
    fun readSystemTelemetry(
        context: Context,
        previousHistory: List<Int> = emptyList(),
        measuredPingMs: Int? = null
    ): JarvisTelemetrySnapshot {
        val appCtx = context.applicationContext
        val batIntent = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        var batteryPct: Int? = null
        var isCharging = false
        var tempC: Float? = null

        if (batIntent != null) {
            val lvl = batIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scl = batIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (lvl >= 0 && scl > 0) batteryPct = ((lvl * 100) / scl).coerceIn(0, 100)

            val st = batIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = batIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            isCharging = plugged != 0 || st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL

            val tenths = batIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
            if (tenths > 0) tempC = tenths / 10f
        }

        var ramUsedPct: Int? = null
        var ramUsedGb: Float? = null
        var ramTotalGb: Float? = null
        runCatching {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            if (mi.totalMem > 0L) {
                val (uGb, tGb, pct) = JarvisHudCardClassifier.formatGbPair(mi.totalMem - mi.availMem, mi.totalMem)
                ramUsedGb = uGb
                ramTotalGb = tGb
                ramUsedPct = pct
            }
        }

        var storageUsedPct: Int? = null
        var storageUsedGb: Float? = null
        var storageFreeGb: Float? = null
        var storageTotalGb: Float? = null
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            if (total > 0L) {
                val used = (total - free).coerceAtLeast(0L)
                val (uGb, tGb, pct) = JarvisHudCardClassifier.formatGbPair(used, total)
                storageUsedGb = uGb
                storageFreeGb = JarvisHudCardClassifier.bytesToGb(free)
                storageTotalGb = tGb
                storageUsedPct = pct
            }
        }

        val networkLabel = readNetworkLabel(appCtx)
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val modelRaw = Build.MODEL.orEmpty().trim()
        val deviceModel = if (manufacturer.isNotBlank() && !modelRaw.startsWith(manufacturer, ignoreCase = true)) {
            "${manufacturer.replaceFirstChar { it.uppercase() }} $modelRaw"
        } else {
            modelRaw.ifBlank { "Android Device" }
        }
        val androidVersion = "Android ${Build.VERSION.RELEASE.orEmpty().ifBlank { Build.VERSION.SDK_INT.toString() }}"

        val newHistory = if (measuredPingMs != null && measuredPingMs >= 0) {
            (previousHistory + measuredPingMs).takeLast(16)
        } else {
            previousHistory
        }

        return JarvisTelemetrySnapshot(
            batteryPct = batteryPct,
            isCharging = isCharging,
            tempC = tempC,
            ramUsedPct = ramUsedPct,
            ramUsedGb = ramUsedGb,
            ramTotalGb = ramTotalGb,
            storageUsedPct = storageUsedPct,
            storageUsedGb = storageUsedGb,
            storageFreeGb = storageFreeGb,
            storageTotalGb = storageTotalGb,
            networkLabel = networkLabel,
            pingMs = measuredPingMs ?: newHistory.lastOrNull(),
            pingHistory = newHistory,
            deviceModel = deviceModel,
            androidVersion = androidVersion,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    private fun readNetworkLabel(context: Context): String = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@runCatching "Offline"
        val network = cm.activeNetwork ?: return@runCatching "Offline"
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching "Offline"
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!validated) return@runCatching "No Internet"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Online"
        }
    }.getOrDefault("Offline")

    /**
     * Measures real TCP round-trip latency (ms) off the main thread. Returns null if offline.
     */
    suspend fun measurePingMs(): Int? = withContext(Dispatchers.IO) {
        val targets = listOf("1.1.1.1" to 443, "8.8.8.8" to 53)
        for ((host, port) in targets) {
            val ms = runCatching {
                Socket().use { socket ->
                    val startNs = System.nanoTime()
                    socket.connect(InetSocketAddress(host, port), 2200)
                    ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                }
            }.getOrNull()
            if (ms != null) return@withContext ms
        }
        null
    }

    /**
     * Reads the latest real non-sensitive notification via VenomNotificationListenerService.
     * Never exposes OTP/redacted content or fabricates fake sender names.
     */
    fun readLatestSafeNotification(context: Context): JarvisCommSnapshot {
        val appCtx = context.applicationContext
        if (!VenomNotificationListenerService.isNotificationAccessEnabled(appCtx)) {
            return JarvisCommSnapshot(
                isAvailable = false,
                statusText = "Enable Notification Access"
            )
        }
        val latest = runCatching {
            VenomNotificationListenerService.getRecentNotifications()
                .firstOrNull { !it.isSensitiveRedacted && (it.title.isNotBlank() || it.text.isNotBlank()) }
        }.getOrNull()

        return if (latest != null) {
            JarvisCommSnapshot(
                senderName = latest.title.ifBlank { latest.appName.ifBlank { JarvisHudCardClassifier.sanitizeAppLabel(latest.packageName) } },
                appLabel = latest.appName.ifBlank { JarvisHudCardClassifier.sanitizeAppLabel(latest.packageName) },
                messagePreview = latest.text.ifBlank { "New notification" }.take(140),
                timestampMs = latest.postedAtMs,
                isAvailable = true,
                statusText = "Live"
            )
        } else {
            JarvisCommSnapshot(
                isAvailable = false,
                statusText = "Listening for incoming messages"
            )
        }
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /**
     * Reuses the verified ExactLocationResolver (Tool #93) when location permission is granted.
     */
    suspend fun resolveLiveLocationIfPermitted(context: Context): ExactLocationCardState? {
        if (!hasLocationPermission(context)) return null
        return runCatching {
            ExactLocationResolver.resolveCurrentLocation(context.applicationContext).toCardState()
        }.getOrNull()
    }

    /**
     * Fetches real current weather + next 4 hourly slots from Open-Meteo (zero API key required)
     * strictly using live device GPS coordinates.
     */
    suspend fun fetchLiveWeather(
        latitude: Double,
        longitude: Double,
        locationLabel: String
    ): JarvisWeatherSnapshot? = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$latitude&longitude=$longitude" +
            "&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code" +
            "&hourly=temperature_2m,weather_code&forecast_hours=5&timezone=auto"
        val req = Request.Builder().url(url).get().build()
        val body = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull() ?: return@withContext null

        parseOpenMeteoJson(body, locationLabel)
    }

    /**
     * Pure JSON parser for Open-Meteo live payload — unit-testable without network.
     */
    fun parseOpenMeteoJson(rawJson: String, locationLabel: String): JarvisWeatherSnapshot? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val current = root["current"]?.jsonObject ?: return@runCatching null
            val tempC = current["temperature_2m"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: return@runCatching null
            val humidity = current["relative_humidity_2m"]?.jsonPrimitive?.intOrNull
            val wind = current["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull?.roundToInt()
            val wmoCode = current["weather_code"]?.jsonPrimitive?.intOrNull ?: 0
            val (condLabel, kind) = JarvisHudCardClassifier.mapWmoWeatherCode(wmoCode)

            val hourlyObj = root["hourly"]?.jsonObject
            val times = hourlyObj?.get("time")?.jsonArray
            val temps = hourlyObj?.get("temperature_2m")?.jsonArray
            val codes = hourlyObj?.get("weather_code")?.jsonArray
            val forecast = buildList {
                if (times != null && temps != null) {
                    val count = minOf(times.size, temps.size)
                    val startIdx = if (count >= 5) 1 else 0
                    for (i in startIdx until count) {
                        if (size >= 4) break
                        val rawTime = times[i].jsonPrimitive.content
                        val hhMm = rawTime.substringAfter('T', rawTime).take(5)
                        val hour24 = JarvisHourlyForecast.parseHour24(hhMm)
                        val tVal = temps[i].jsonPrimitive.doubleOrNull?.roundToInt() ?: continue
                        val cVal = codes?.getOrNull(i)?.jsonPrimitive?.intOrNull ?: wmoCode
                        add(
                            JarvisHourlyForecast(
                                hourLabel = hhMm,
                                tempC = tVal,
                                kind = JarvisHudCardClassifier.mapWmoWeatherCode(cVal).second,
                                hourOfDay24 = hour24
                            )
                        )
                    }
                }
            }

            val localHour24 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            JarvisWeatherSnapshot(
                tempC = tempC,
                conditionLabel = condLabel,
                kind = kind,
                humidityPct = humidity,
                windKph = wind,
                hourly = forecast,
                locationLabel = locationLabel,
                isNight = JarvisHudCardClassifier.isNightHour(localHour24),
                updatedAtMs = System.currentTimeMillis(),
                statusText = "Live"
            )
        }.getOrNull()
    }

    private val OG_IMAGE_META_REGEX = Regex(
        """<meta[^>]+(?:property|name)\s*=\s*["'](?:og:image:secure_url|og:image|twitter:image:src|twitter:image)["'][^>]+content\s*=\s*["']([^"']+)["']""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val OG_IMAGE_REV_REGEX = Regex(
        """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["'](?:og:image:secure_url|og:image|twitter:image:src|twitter:image)["']""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val JSON_LD_IMAGE_REGEX = Regex(
        """"image"\s*:\s*(?:\[\s*)?["'](https://[^"']+\.(?:jpg|jpeg|png|webp)[^"']*)["']""",
        setOf(RegexOption.IGNORE_CASE)
    )

    /**
     * Pure HTTPS-only `og:image` / `twitter:image` / JSON-LD extractor with relative URL resolution.
     * Returns "" on non-HTTPS, data:, or malformed tags.
     */
    fun extractOgImageUrl(html: String?, baseUrl: String = ""): String {
        return extractAllOgImageUrls(html, baseUrl).firstOrNull().orEmpty()
    }

    /**
     * Pure HTTPS-only multi-image extractor & deduplicator for 3-5 image HUD carousel.
     */
    fun extractAllOgImageUrls(html: String?, baseUrl: String = "", maxCount: Int = 5): List<String> {
        if (html.isNullOrBlank()) return emptyList()
        val rawCandidates = mutableListOf<String>()
        OG_IMAGE_META_REGEX.findAll(html).forEach { rawCandidates += it.groupValues[1] }
        OG_IMAGE_REV_REGEX.findAll(html).forEach { rawCandidates += it.groupValues[1] }
        JSON_LD_IMAGE_REGEX.findAll(html).forEach { rawCandidates += it.groupValues[1] }
        return dedupeHttpsImageUrls(rawCandidates.map { resolveAndSanitizeHttpsUrl(it, baseUrl) }, maxCount)
    }

    fun dedupeHttpsImageUrls(candidates: List<String>, maxCount: Int = 5): List<String> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<String>()
        for (raw in candidates) {
            val clean = sanitizeHttpsUrl(raw)
            if (clean.isBlank()) continue
            val lower = clean.lowercase()
            if (lower.contains("1x1") || lower.contains("pixel") || lower.endsWith(".svg")) continue
            val key = clean.substringBefore('?').lowercase()
            if (seen.add(key)) {
                result += clean
                if (result.size >= maxCount) break
            }
        }
        return result
    }

    /**
     * Pure HTTPS-only Wikipedia REST summary JSON thumbnail extractor.
     */
    fun extractWikipediaThumbnailUrl(rawJson: String?): String {
        if (rawJson.isNullOrBlank()) return ""
        val raw = runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            root["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.content
                ?: root["originalimage"]?.jsonObject?.get("source")?.jsonPrimitive?.content
        }.getOrNull().orEmpty()
        return sanitizeHttpsUrl(raw)
    }

    /**
     * Pure parser for MediaWiki `generator=search&prop=pageimages|extracts` API response.
     * Returns the best real HTTPS thumbnail + article extract + canonical URL (zero fabricated data).
     */
    fun extractWikipediaSearchResult(rawJson: String?): WebIntelMediaResult? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val pages = root["query"]?.jsonObject?.get("pages")?.jsonObject ?: return@runCatching null
            val sorted = pages.values
                .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                .sortedBy { it["index"]?.jsonPrimitive?.intOrNull ?: 99 }
            val best = sorted.firstOrNull {
                sanitizeHttpsUrl(it["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.content.orEmpty()).isNotBlank()
            } ?: sorted.firstOrNull() ?: return@runCatching null

            val title = best["title"]?.jsonPrimitive?.content.orEmpty().trim()
            val extract = best["extract"]?.jsonPrimitive?.content.orEmpty().replace(Regex("\\s+"), " ").trim()
            val thumb = sanitizeHttpsUrl(best["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.content.orEmpty())
            val slug = runCatching { URLEncoder.encode(title.replace(' ', '_'), "UTF-8") }.getOrDefault("")
            val articleUrl = if (slug.isNotBlank()) "https://en.wikipedia.org/wiki/$slug" else ""
            if (title.isBlank() && thumb.isBlank()) return@runCatching null
            WebIntelMediaResult(
                imageUrl = thumb,
                resolvedTitle = title,
                resolvedSummary = extract,
                resolvedUrl = articleUrl,
                resolvedDomain = if (articleUrl.isNotBlank()) "en.wikipedia.org" else ""
            )
        }.getOrNull()
    }

    private fun resolveAndSanitizeHttpsUrl(raw: String, baseUrl: String): String {
        val clean = raw.trim().replace("&amp;", "&")
        if (clean.isBlank() || clean.startsWith("data:", true) || clean.startsWith("javascript:", true)) return ""
        if (clean.startsWith("https://", true)) return sanitizeHttpsUrl(clean)
        if (clean.startsWith("http://", true)) return "" // refuse insecure http images
        if (clean.startsWith("//")) return sanitizeHttpsUrl("https:$clean")
        if (clean.startsWith("/") && baseUrl.startsWith("https://", true)) {
            return runCatching {
                val uri = java.net.URI(baseUrl)
                sanitizeHttpsUrl("https://${uri.host}$clean")
            }.getOrDefault("")
        }
        return ""
    }

    private fun sanitizeHttpsUrl(raw: String): String {
        val clean = raw.trim().replace("&amp;", "&")
        return if (clean.startsWith("https://", ignoreCase = true) && clean.length > 10 && !clean.contains(" ")) {
            clean
        } else {
            ""
        }
    }

    /**
     * Resolves real source images (following Gemini `grounding-api-redirect` URLs cleanly) and falls
     * back to Wikipedia MediaWiki Search + PageImages API for Hinglish/English entity queries.
     * Never fabricates URLs or bypasses CAPTCHAs.
     */
    suspend fun resolveWebIntelMedia(
        query: String,
        sources: List<SearchSourceLink>
    ): WebIntelMediaResult = withContext(Dispatchers.IO) {
        var firstResolvedDomain = ""
        var firstResolvedUrl = ""

        // 1) Try grounded source URLs (follows Vertex grounding redirects to real publisher pages)
        for (src in sources.take(3)) {
            val url = sanitizeHttpsUrl(src.url)
            if (url.isBlank()) continue
            val hit = runCatching {
                httpClient.newCall(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", BROWSER_USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml")
                        .get()
                        .build()
                ).execute().use { resp ->
                    val finalUrl = resp.request.url.toString()
                    val finalHost = resp.request.url.host.removePrefix("www.").lowercase()
                    if (firstResolvedUrl.isBlank() && finalHost != "vertexaisearch.cloud.google.com") {
                        firstResolvedUrl = finalUrl
                        firstResolvedDomain = finalHost
                    }
                    if (!resp.isSuccessful) return@use null
                    val ct = resp.header("Content-Type").orEmpty()
                    if (!ct.contains("text/html", ignoreCase = true)) return@use null
                    val html = resp.body?.source()?.let { s ->
                        runCatching { s.request(262_144L) }
                        val avail = minOf(s.buffer.size, 262_144L)
                        if (avail > 0L) s.buffer.readUtf8(avail) else ""
                    }.orEmpty()
                    val ogImg = extractOgImageUrl(html, finalUrl)
                    if (ogImg.isNotBlank()) {
                        WebIntelMediaResult(
                            imageUrl = ogImg,
                            resolvedUrl = finalUrl,
                            resolvedDomain = finalHost
                        )
                    } else null
                }
            }.getOrNull()
            if (hit != null && hit.imageUrl.isNotBlank()) return@withContext hit
        }

        // 2) Fallback: official Wikipedia MediaWiki Search + PageImages API (handles Hinglish/English queries!)
        val normalized = JarvisHudCardClassifier.normalizeEntitySearchQuery(query)
        val wikiHit = if (normalized.length >= 2) fetchWikipediaSearch(normalized) else null
        if (wikiHit != null) {
            return@withContext wikiHit.copy(
                resolvedUrl = wikiHit.resolvedUrl.ifBlank { firstResolvedUrl },
                resolvedDomain = wikiHit.resolvedDomain.ifBlank { firstResolvedDomain }
            )
        }

        // 3) Return resolved real source domain/URL even if publisher has no og:image
        WebIntelMediaResult(
            resolvedUrl = firstResolvedUrl,
            resolvedDomain = firstResolvedDomain
        )
    }

    suspend fun fetchWikipediaSearch(cleanQuery: String): WebIntelMediaResult? = withContext(Dispatchers.IO) {
        val encoded = runCatching { URLEncoder.encode(cleanQuery.trim(), "UTF-8") }.getOrDefault("")
        if (encoded.isBlank()) return@withContext null
        val wikiUrl = "https://en.wikipedia.org/w/api.php" +
            "?action=query&generator=search&gsrsearch=$encoded&gsrlimit=4" +
            "&prop=pageimages|extracts&piprop=thumbnail&pithumbsize=640" +
            "&exintro=1&explaintext=1&exsentences=2&format=json"
        runCatching {
            httpClient.newCall(
                Request.Builder()
                    .url(wikiUrl)
                    .header("User-Agent", "VenomAI-Android/1.0 (https://github.com/mdshahiid09-bit/venom-ai)")
                    .get()
                    .build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) null else extractWikipediaSearchResult(resp.body?.string())
            }
        }.getOrNull()
    }

    suspend fun resolveLiveWebCard(query: String): JarvisHudCardData? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext null
        val normalized = JarvisHudCardClassifier.normalizeEntitySearchQuery(clean)
        val wiki = fetchWikipediaSearch(normalized) ?: return@withContext null
        val sources = if (wiki.resolvedUrl.isNotBlank()) {
            listOf(SearchSourceLink(title = wiki.resolvedDomain.ifBlank { "Wikipedia" }, url = wiki.resolvedUrl))
        } else emptyList()
        JarvisHudCardData(
            id = "web_live_${System.currentTimeMillis()}",
            type = JarvisHudCardType.WEB_SEARCH,
            title = wiki.resolvedTitle.ifBlank { clean },
            subtitle = if (wiki.resolvedDomain.isNotBlank()) "SOURCE: ${wiki.resolvedDomain.uppercase()}" else "LIVE WEB INTELLIGENCE",
            body = wiki.resolvedSummary.ifBlank { "Verified source found for $clean." }.take(340),
            imageUrl = wiki.imageUrl,
            sources = sources,
            primaryUrl = wiki.resolvedUrl,
            isLiveIndicator = true
        )
    }

    /**
     * Bounded OkHttp + LRU in-memory bitmap loader for live article thumbnails (HTTPS only, zero OOM risk).
     */
    suspend fun loadThumbnail(url: String): Bitmap? = withContext(Dispatchers.IO) {
        val clean = sanitizeHttpsUrl(url)
        if (clean.isBlank()) return@withContext null
        synchronized(thumbnailCache) {
            thumbnailCache.get(clean)?.let { return@withContext it }
        }
        val bytes = runCatching {
            httpClient.newCall(
                Request.Builder()
                    .url(clean)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .get()
                    .build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val len = resp.body?.contentLength() ?: 0L
                if (len > 5_000_000L) return@use null
                resp.body?.bytes()
            }
        }.getOrNull() ?: return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 720) sample *= 2

        val decoded = runCatching {
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }.getOrNull() ?: return@withContext null

        synchronized(thumbnailCache) {
            thumbnailCache.put(clean, decoded)
        }
        decoded
    }
}
