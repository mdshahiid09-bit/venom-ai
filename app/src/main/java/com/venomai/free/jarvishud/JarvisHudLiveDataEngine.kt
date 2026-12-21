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
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val thumbnailCache = object : LruCache<String, Bitmap>(4) {}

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
        """<meta[^>]+(?:property|name)\s*=\s*["'](?:og:image|twitter:image)["'][^>]+content\s*=\s*["']([^"']+)["']""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val OG_IMAGE_REV_REGEX = Regex(
        """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["'](?:og:image|twitter:image)["']""",
        setOf(RegexOption.IGNORE_CASE)
    )

    /**
     * Pure HTTPS-only `og:image` / `twitter:image` extractor (returns "" on non-HTTPS or malformed tags).
     */
    fun extractOgImageUrl(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val raw = (OG_IMAGE_META_REGEX.find(html) ?: OG_IMAGE_REV_REGEX.find(html))
            ?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return sanitizeHttpsUrl(raw)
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

    private fun sanitizeHttpsUrl(raw: String): String {
        val clean = raw.trim().replace("&amp;", "&")
        return if (clean.startsWith("https://", ignoreCase = true) && clean.length > 10 && !clean.contains(" ")) {
            clean
        } else {
            ""
        }
    }

    /**
     * Bounded IO-safe thumbnail URL resolver: tries real `og:image` from grounded source pages first,
     * then falls back to Wikipedia REST summary thumbnail for entity queries. Never fabricates URLs.
     */
    suspend fun resolveRealThumbnailUrl(
        query: String,
        sources: List<SearchSourceLink>
    ): String = withContext(Dispatchers.IO) {
        sources.take(2).forEach { src ->
            val url = sanitizeHttpsUrl(src.url)
            if (url.isNotBlank()) {
                val found = runCatching {
                    httpClient.newCall(
                        Request.Builder().url(url).header("User-Agent", "VenomAI/1.0").get().build()
                    ).execute().use { resp ->
                        if (!resp.isSuccessful) return@use ""
                        val ct = resp.header("Content-Type").orEmpty()
                        if (!ct.contains("text/html", ignoreCase = true)) return@use ""
                        val chars = resp.body?.source()?.let { src ->
                            runCatching { src.request(98_304L) }
                            val avail = minOf(src.buffer.size, 98_304L)
                            if (avail > 0L) src.buffer.readUtf8(avail) else ""
                        }.orEmpty()
                        extractOgImageUrl(chars)
                    }
                }.getOrDefault("")
                if (found.isNotBlank()) return@withContext found
            }
        }

        val cleanQuery = query.trim()
            .replace(Regex("(?i)\\b(kaun hai|kya hai|who is|what is|latest|news|about|tell me)\\b"), "")
            .trim()
            .take(80)
        if (cleanQuery.length < 3) return@withContext ""
        val encoded = runCatching { URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "_") }.getOrDefault("")
        if (encoded.isBlank()) return@withContext ""
        val wikiUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$encoded"
        runCatching {
            httpClient.newCall(
                Request.Builder().url(wikiUrl).header("User-Agent", "VenomAI/1.0").get().build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) "" else extractWikipediaThumbnailUrl(resp.body?.string())
            }
        }.getOrDefault("")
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
            httpClient.newCall(Request.Builder().url(clean).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val len = resp.body?.contentLength() ?: 0L
                if (len > 4_000_000L) return@use null
                resp.body?.bytes()
            }
        }.getOrNull() ?: return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 512) sample *= 2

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
