package com.venomai.free.jarvishud

import com.venomai.free.data.model.ExactLocationCardState
import com.venomai.free.data.model.SearchSourceLink
import kotlinx.serialization.Serializable
import java.net.URI

/**
 * Display modes for the floating JARVIS Holographic HUD.
 * FULL_SCREEN_JARVIS reproduces the complete reference 1 floating HUD experience.
 */
@Serializable
enum class JarvisHudDisplayMode(val id: String, val label: String, val subtitle: String) {
    FULL_SCREEN_JARVIS(
        id = "full_screen_jarvis",
        label = "Full-Screen HUD",
        subtitle = "3D V-Reactor, Globe, Telemetry & Voice Portal"
    ),
    HOLOGRAPHIC_PANEL(
        id = "holographic_panel",
        label = "Holographic Panel",
        subtitle = "Upper-center translucent glass card"
    ),
    DYNAMIC_CAPSULE(
        id = "dynamic_capsule",
        label = "Dynamic Capsule",
        subtitle = "Compact top floating strip"
    ),
    CORNER_HUD(
        id = "corner_hud",
        label = "Corner HUD",
        subtitle = "Side-aligned low-obstruction card"
    );

    companion object {
        fun fromId(raw: String?): JarvisHudDisplayMode =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: CORNER_HUD
    }
}

@Serializable
enum class JarvisHudCardSize(val label: String, val widthFraction: Float) {
    SMALL("S", 0.74f),
    MEDIUM("M", 0.88f),
    LARGE("L", 0.94f);

    fun next(): JarvisHudCardSize = when (this) {
        SMALL -> MEDIUM
        MEDIUM -> LARGE
        LARGE -> SMALL
    }
}

/**
 * Cinematic lighting palettes anchored to deep obsidian (#030610) & midnight navy (#071426).
 */
@Serializable
enum class JarvisHudThemePreset(
    val id: String,
    val label: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val accentHex: Long,
    val deepVioletHex: Long,
    val glassHex: Long,
    val isPaid: Boolean
) {
    CYAN_VIOLET(
        id = "cyan_violet",
        label = "Cyan-Violet",
        primaryHex = 0xFF00E5FF,
        secondaryHex = 0xFF9333FF,
        accentHex = 0xFF7CEEFF,
        deepVioletHex = 0xFF5B21B6,
        glassHex = 0xFF071426,
        isPaid = false
    ),
    ARC_CYAN(
        id = "arc_cyan",
        label = "Arc Cyan",
        primaryHex = 0xFF00F0FF,
        secondaryHex = 0xFF0EA5E9,
        accentHex = 0xFF7CEEFF,
        deepVioletHex = 0xFF0369A1,
        glassHex = 0xFF040D1A,
        isPaid = false
    ),
    STEALTH_AMBER(
        id = "stealth_amber",
        label = "Stealth Amber",
        primaryHex = 0xFFFFB300,
        secondaryHex = 0xFFFF6D00,
        accentHex = 0xFFFFE082,
        deepVioletHex = 0xFF9A3412,
        glassHex = 0xFF140D05,
        isPaid = true
    ),
    CRIMSON_COMBAT(
        id = "crimson_combat",
        label = "Crimson Core",
        primaryHex = 0xFFFF3366,
        secondaryHex = 0xFF9333FF,
        accentHex = 0xFFFF90B3,
        deepVioletHex = 0xFF5B21B6,
        glassHex = 0xFF140712,
        isPaid = true
    ),
    EMERALD_OPS(
        id = "emerald_ops",
        label = "Emerald Ops",
        primaryHex = 0xFF10F5A0,
        secondaryHex = 0xFF00E5FF,
        accentHex = 0xFF86EFAC,
        deepVioletHex = 0xFF047857,
        glassHex = 0xFF051310,
        isPaid = true
    ),
    ROYAL_GOLD(
        id = "royal_gold",
        label = "Royal Gold",
        primaryHex = 0xFFFFD54F,
        secondaryHex = 0xFF38BDF8,
        accentHex = 0xFFFFECB3,
        deepVioletHex = 0xFF92400E,
        glassHex = 0xFF121006,
        isPaid = true
    );

    companion object {
        fun fromId(raw: String?): JarvisHudThemePreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: CYAN_VIOLET
    }
}

@Serializable
enum class JarvisHudCardType(val tag: String, val displayLabel: String) {
    AI_RESPONSE("HOLO // RESPONSE", "AI Response"),
    WEB_SEARCH("WEB INTELLIGENCE", "Web Intelligence"),
    WEATHER("WEATHER LIVE", "Weather Live"),
    LOCATION("LOCATION RADAR", "Location Radar"),
    SYSTEM_INFO("SYSTEM TELEMETRY", "System Telemetry"),
    COMM("COMMUNICATION HUD", "Communication HUD"),
    MISSION("MISSION STATUS", "Mission Status"),
    MEDIA("MEDIA STREAM", "Media Stream"),
    GENERIC_TOOL("COMMAND STATUS", "Command Output")
}

@Serializable
enum class JarvisAssistantPhase(val label: String) {
    IDLE("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("THINKING"),
    PROCESSING("PROCESSING"),
    SPEAKING("SPEAKING"),
    ERROR("ALERT")
}

enum class JarvisWeatherKind { CLEAR, PARTLY_CLOUDY, CLOUDY, RAIN, STORM, FOG, SNOW }

enum class JarvisMissionState { DONE, ACTIVE, NEXT, ERROR }

@Serializable
data class JarvisHudMetric(
    val label: String,
    val value: String,
    val fraction: Float = -1f,
    val isAlert: Boolean = false
)

data class JarvisHourlyForecast(
    val hourLabel: String,
    val tempC: Int,
    val kind: JarvisWeatherKind,
    val hourOfDay24: Int = parseHour24(hourLabel)
) {
    val isNight: Boolean get() = JarvisHudCardClassifier.isNightHour(hourOfDay24)

    companion object {
        fun parseHour24(label: String): Int =
            label.trim().substringBefore(':').toIntOrNull()?.coerceIn(0, 23) ?: 12
    }
}

data class JarvisWeatherSnapshot(
    val tempC: Int? = null,
    val conditionLabel: String = "",
    val kind: JarvisWeatherKind = JarvisWeatherKind.PARTLY_CLOUDY,
    val humidityPct: Int? = null,
    val windKph: Int? = null,
    val hourly: List<JarvisHourlyForecast> = emptyList(),
    val locationLabel: String = "",
    val isNight: Boolean = false,
    val updatedAtMs: Long = 0L,
    val statusText: String = "Awaiting GPS"
) {
    val hasLiveData: Boolean get() = tempC != null
}

data class JarvisTelemetrySnapshot(
    val batteryPct: Int? = null,
    val isCharging: Boolean = false,
    val tempC: Float? = null,
    val ramUsedPct: Int? = null,
    val ramUsedGb: Float? = null,
    val ramTotalGb: Float? = null,
    val storageUsedPct: Int? = null,
    val storageUsedGb: Float? = null,
    val storageFreeGb: Float? = null,
    val storageTotalGb: Float? = null,
    val networkLabel: String = "Checking",
    val pingMs: Int? = null,
    val pingHistory: List<Int> = emptyList(),
    val deviceModel: String = "",
    val androidVersion: String = "",
    val updatedAtMs: Long = 0L
) {
    val isBatteryAlert: Boolean get() = JarvisHudCardClassifier.isBatteryAlert(batteryPct)
    val isTempAlert: Boolean get() = JarvisHudCardClassifier.isTempAlert(tempC)
    val isRamAlert: Boolean get() = JarvisHudCardClassifier.isRamAlert(ramUsedPct)
    val isStorageAlert: Boolean get() = JarvisHudCardClassifier.isStorageAlert(storageUsedPct)
}

data class JarvisCommSnapshot(
    val senderName: String = "",
    val appLabel: String = "",
    val messagePreview: String = "",
    val timestampMs: Long = 0L,
    val isAvailable: Boolean = false,
    val statusText: String = "No incoming messages"
)

data class JarvisMissionStep(
    val id: String,
    val label: String,
    val state: JarvisMissionState,
    val progress: Float = when (state) {
        JarvisMissionState.DONE -> 1f
        JarvisMissionState.ACTIVE -> 0.55f
        JarvisMissionState.ERROR -> 1f
        JarvisMissionState.NEXT -> 0f
    }
)

@Serializable
data class JarvisHudConfig(
    val configVersion: Int = CURRENT_CONFIG_VERSION,
    val hudEnabled: Boolean = true,
    val showOverOtherApps: Boolean = true,
    val displayMode: JarvisHudDisplayMode = JarvisHudDisplayMode.CORNER_HUD,
    val themeId: String = JarvisHudThemePreset.CYAN_VIOLET.id,
    val glassOpacity: Float = 0.90f,
    val cardScale: Float = 1.0f,
    val autoFadeSeconds: Int = 0, // 0 = stay open until explicit Close or voice sleep
    val arcReactorFxEnabled: Boolean = true,
    val particlesEnabled: Boolean = true,
    val scanlineAndBracketsEnabled: Boolean = true,
    val voiceSyncedGlowEnabled: Boolean = true,
    val pauseOnThermalWarning: Boolean = true,
    val showAiResponses: Boolean = true,
    val showWebSearchCards: Boolean = true,
    val showWeatherCards: Boolean = true,
    val showLocationCards: Boolean = true,
    val showSystemCards: Boolean = true,
    val showCommCards: Boolean = true,
    val showMissionCards: Boolean = true
) {
    companion object {
        const val CURRENT_CONFIG_VERSION = 5
    }
    fun resolvedTheme(isPaidPlan: Boolean): JarvisHudThemePreset {
        val requested = JarvisHudThemePreset.fromId(themeId)
        return if (requested.isPaid && !isPaidPlan) JarvisHudThemePreset.CYAN_VIOLET else requested
    }

    fun isCardTypeEnabled(type: JarvisHudCardType): Boolean = when (type) {
        JarvisHudCardType.AI_RESPONSE -> showAiResponses
        JarvisHudCardType.WEB_SEARCH -> showWebSearchCards
        JarvisHudCardType.WEATHER -> showWeatherCards
        JarvisHudCardType.LOCATION -> showLocationCards
        JarvisHudCardType.SYSTEM_INFO -> showSystemCards
        JarvisHudCardType.COMM -> showCommCards
        JarvisHudCardType.MISSION -> showMissionCards
        JarvisHudCardType.MEDIA, JarvisHudCardType.GENERIC_TOOL -> showSystemCards || showMissionCards
    }
}

/**
 * Real-data holographic card envelope rendered over any Android app or inside the 2x3 dashboard.
 */
data class JarvisHudCardData(
    val id: String,
    val type: JarvisHudCardType,
    val tag: String = type.tag,
    val title: String,
    val subtitle: String = "",
    val body: String = "",
    val imageUrl: String = "",
    val imageUrls: List<String> = emptyList(),
    val imageSourceUrls: List<String> = emptyList(),
    val metrics: List<JarvisHudMetric> = emptyList(),
    val sources: List<SearchSourceLink> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeMeters: Double? = null,
    val primaryUrl: String = "",
    val isResolvingMedia: Boolean = false,
    val isLiveIndicator: Boolean = false,
    val isPinned: Boolean = false,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

object JarvisHudCardClassifier {

    private val PERCENT_REGEX = Regex("""(\d{1,3})\s*%""")
    private val TEMP_C_REGEX = Regex("""(-?\d{1,3}(?:\.\d)?)\s*°\s*C""", RegexOption.IGNORE_CASE)
    private val HUMIDITY_REGEX = Regex("""humidity[:\s]*(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val WIND_REGEX = Regex("""wind[:\s]*([\d.]+\s*(?:km/h|kph|m/s|mph))""", RegexOption.IGNORE_CASE)
    private val RAM_REGEX = Regex("""ram[:\s]*(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val STORAGE_REGEX = Regex("""storage[:\s]*(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val BATTERY_REGEX = Regex("""battery[:\s]*(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)

    fun isNightHour(hour24: Int): Boolean {
        val h = ((hour24 % 24) + 24) % 24
        return h >= 19 || h < 6
    }

    fun isBatteryAlert(pct: Int?): Boolean = pct != null && pct <= 15
    fun isTempAlert(tempC: Float?): Boolean = tempC != null && tempC >= 40f
    fun isRamAlert(pct: Int?): Boolean = pct != null && pct >= 88
    fun isStorageAlert(pct: Int?): Boolean = pct != null && pct >= 90

    fun bytesToGb(bytes: Long): Float = (bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()

    fun formatGbPair(usedBytes: Long, totalBytes: Long): Triple<Float, Float, Int> {
        if (totalBytes <= 0L) return Triple(0f, 0f, 0)
        val safeUsed = usedBytes.coerceIn(0L, totalBytes)
        val pct = ((safeUsed * 100L) / totalBytes).toInt().coerceIn(0, 100)
        return Triple(bytesToGb(safeUsed), bytesToGb(totalBytes), pct)
    }

    fun formatGb(value: Float): String = String.format(java.util.Locale.US, "%.1f GB", value.coerceAtLeast(0f))

    fun inferWeatherKindFromText(text: String?): JarvisWeatherKind {
        val low = text?.lowercase().orEmpty()
        return when {
            low.contains("thunder") || low.contains("storm") -> JarvisWeatherKind.STORM
            low.contains("snow") || low.contains("sleet") -> JarvisWeatherKind.SNOW
            low.contains("rain") || low.contains("drizzle") || low.contains("shower") -> JarvisWeatherKind.RAIN
            low.contains("fog") || low.contains("mist") || low.contains("haze") -> JarvisWeatherKind.FOG
            low.contains("partly") -> JarvisWeatherKind.PARTLY_CLOUDY
            low.contains("cloud") || low.contains("overcast") -> JarvisWeatherKind.CLOUDY
            low.contains("clear") || low.contains("sunny") -> JarvisWeatherKind.CLEAR
            else -> JarvisWeatherKind.PARTLY_CLOUDY
        }
    }

    private val HINGLISH_STOP_WORDS = setOf(
        "kaun", "kya", "kahan", "kaha", "kab", "kaise", "kyun", "hai", "hain", "tha", "thi",
        "ka", "ki", "ke", "mein", "me", "par", "se", "ko", "batao", "bata", "dikhao", "dikha",
        "baare", "bare", "mera", "mere", "abhi", "please", "pls", "venom", "hey", "jarvis",
        "who", "what", "where", "when", "why", "how", "is", "are", "the", "of", "in", "on",
        "for", "about", "tell", "show", "give", "find", "search", "google", "latest", "news",
        "update", "today", "current", "aaj", "kiya", "karo", "kr", "do"
    )

    /**
     * Normalizes English or Hinglish voice queries (e.g. "India ka PM kaun hai") into clean
     * entity search keywords ("India PM") for real Wikipedia / web image lookup.
     */
    fun normalizeEntitySearchQuery(raw: String): String {
        val cleaned = raw.replace(Regex("[^\\p{L}\\p{N}\\s'-]"), " ")
            .trim()
        val tokens = cleaned.split(Regex("\\s+"))
            .filter { it.length >= 2 && it.lowercase(java.util.Locale.ROOT) !in HINGLISH_STOP_WORDS }
        val result = (if (tokens.isNotEmpty()) tokens else cleaned.split(Regex("\\s+")).filter { it.isNotBlank() })
            .take(5)
            .joinToString(" ")
        return result.trim().take(80)
    }

    fun extractDomain(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return ""
        return runCatching {
            URI(trimmed).host?.removePrefix("www.")?.lowercase().orEmpty()
        }.getOrDefault("")
            .ifBlank { trimmed.substringAfter("://").substringBefore("/").removePrefix("www.") }
    }

    fun formatCoordinates(lat: Double, lon: Double): String {
        val latDir = if (lat >= 0.0) "N" else "S"
        val lonDir = if (lon >= 0.0) "E" else "W"
        return "%.4f° %s, %.4f° %s".format(kotlin.math.abs(lat), latDir, kotlin.math.abs(lon), lonDir)
    }

    fun mapWmoWeatherCode(code: Int): Pair<String, JarvisWeatherKind> = when (code) {
        0 -> "CLEAR SKY" to JarvisWeatherKind.CLEAR
        1 -> "MAINLY CLEAR" to JarvisWeatherKind.CLEAR
        2 -> "PARTLY CLOUDY" to JarvisWeatherKind.PARTLY_CLOUDY
        3 -> "OVERCAST" to JarvisWeatherKind.CLOUDY
        45, 48 -> "FOG" to JarvisWeatherKind.FOG
        51, 53, 55, 56, 57 -> "DRIZZLE" to JarvisWeatherKind.RAIN
        61, 80 -> "LIGHT RAIN" to JarvisWeatherKind.RAIN
        63, 81 -> "RAIN" to JarvisWeatherKind.RAIN
        65, 66, 67, 82 -> "HEAVY RAIN" to JarvisWeatherKind.RAIN
        71, 73, 75, 77, 85, 86 -> "SNOW" to JarvisWeatherKind.SNOW
        95, 96, 99 -> "THUNDERSTORM" to JarvisWeatherKind.STORM
        else -> "CLOUDY" to JarvisWeatherKind.CLOUDY
    }

    fun fromLocationCard(
        card: ExactLocationCardState,
        id: String = "loc_${System.currentTimeMillis()}"
    ): JarvisHudCardData {
        val isOk = card.status.equals("OK", ignoreCase = true)
        val headline = when {
            card.village.isNotBlank() && card.city.isNotBlank() && !card.village.equals(card.city, true) ->
                "${card.village}, ${card.city}".uppercase()
            card.city.isNotBlank() && card.state.isNotBlank() ->
                "${card.city}, ${card.state}".uppercase()
            card.formattedLocation.isNotBlank() -> card.formattedLocation.uppercase()
            else -> if (isOk) "LOCATION LOCKED" else "GPS UNAVAILABLE"
        }
        val coordLine = if (card.latitude != null && card.longitude != null) {
            formatCoordinates(card.latitude, card.longitude)
        } else {
            ""
        }
        val metrics = buildList {
            if (coordLine.isNotBlank()) add(JarvisHudMetric("GPS", coordLine))
            card.accuracyMeters?.let { add(JarvisHudMetric("ACC", "±${it}m")) }
        }
        return JarvisHudCardData(
            id = id,
            type = JarvisHudCardType.LOCATION,
            title = headline,
            subtitle = coordLine.ifBlank { card.provider.uppercase() },
            body = if (isOk) card.formattedLocation else card.message.ifBlank { "Unable to acquire GPS fix." },
            metrics = metrics,
            latitude = card.latitude,
            longitude = card.longitude,
            primaryUrl = card.mapsUrl,
            isLiveIndicator = isOk,
            isError = !isOk
        )
    }

    fun fromWebGrounding(
        searchQueries: List<String>,
        sources: List<SearchSourceLink>,
        summaryText: String = "",
        id: String = "web_${System.currentTimeMillis()}"
    ): JarvisHudCardData? {
        val query = searchQueries.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            .ifBlank { if (sources.isNotEmpty()) "Live Web Search" else "" }
        if (query.isBlank() && sources.isEmpty()) return null
        val uniqueSources = sources.filter { it.url.isNotBlank() }.distinctBy { it.url }.take(4)
        val sourceLine = uniqueSources.joinToString(" / ") { extractDomain(it.url).uppercase() }
            .ifBlank { "LIVE WEB SEARCH" }
        return JarvisHudCardData(
            id = id,
            type = JarvisHudCardType.WEB_SEARCH,
            title = query,
            subtitle = "SOURCE: $sourceLine",
            body = summaryText.trim().take(280),
            sources = uniqueSources,
            primaryUrl = uniqueSources.firstOrNull()?.url.orEmpty(),
            isLiveIndicator = true
        )
    }

    fun fromAiResponse(
        text: String,
        id: String = "ai_live"
    ): JarvisHudCardData? {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.length < 3) return null
        return JarvisHudCardData(
            id = id,
            type = JarvisHudCardType.AI_RESPONSE,
            title = "VENOM AI",
            subtitle = "Voice intelligence",
            body = cleaned.take(320),
            isLiveIndicator = true
        )
    }

    fun fromToolResult(
        toolName: String,
        args: Map<String, String>,
        responseText: String,
        chatNotice: String,
        isError: Boolean,
        id: String = "tool_${System.currentTimeMillis()}"
    ): JarvisHudCardData? {
        val name = toolName.lowercase().trim()
        val raw = responseText.trim()
        if (raw.isBlank() && chatNotice.isBlank()) return null
        if (name in SILENT_TOOLS) return null

        return when {
            name == "web_search_tool" -> {
                val query = args["query"]?.trim().orEmpty().ifBlank { "Web Search" }
                val firstUrl = Regex("""https?://[^\s)\]]+""").find(raw)?.value.orEmpty()
                val domain = extractDomain(firstUrl).uppercase().ifBlank { "WEB SEARCH" }
                JarvisHudCardData(
                    id = id,
                    type = JarvisHudCardType.WEB_SEARCH,
                    title = query,
                    subtitle = "SOURCE: $domain",
                    body = raw.take(280),
                    sources = if (firstUrl.isNotBlank()) {
                        listOf(SearchSourceLink(title = extractDomain(firstUrl), url = firstUrl))
                    } else {
                        emptyList()
                    },
                    primaryUrl = firstUrl,
                    isLiveIndicator = !isError,
                    isError = isError
                )
            }

            name.contains("weather") -> {
                val temp = TEMP_C_REGEX.find(raw)?.groupValues?.getOrNull(1)
                val humidity = HUMIDITY_REGEX.find(raw)?.groupValues?.getOrNull(1)
                val wind = WIND_REGEX.find(raw)?.groupValues?.getOrNull(1)
                val metrics = buildList {
                    temp?.let { t ->
                        val v = t.toFloatOrNull()
                        add(JarvisHudMetric("TMP", "${t}°C", if (v != null) ((v + 10f) / 60f).coerceIn(0.05f, 1f) else -1f))
                    }
                    humidity?.let { h ->
                        val v = h.toFloatOrNull()
                        add(JarvisHudMetric("HUM", "${h}%", if (v != null) (v / 100f).coerceIn(0f, 1f) else -1f))
                    }
                    wind?.let { add(JarvisHudMetric("WIND", it.uppercase())) }
                }
                JarvisHudCardData(
                    id = id,
                    type = JarvisHudCardType.WEATHER,
                    title = args["city"]?.takeIf { it.isNotBlank() } ?: "Weather Live",
                    subtitle = chatNotice.ifBlank { "Atmospheric telemetry" },
                    body = raw.take(240),
                    metrics = metrics,
                    isLiveIndicator = !isError,
                    isError = isError
                )
            }

            name in SYSTEM_TOOLS -> {
                val metrics = extractSystemMetrics(raw, name)
                val label = SYSTEM_TOOL_LABELS[name] ?: humanizeToolName(name)
                JarvisHudCardData(
                    id = id,
                    type = JarvisHudCardType.SYSTEM_INFO,
                    title = label,
                    subtitle = chatNotice.ifBlank { if (isError) "Diagnostic alert" else "Live telemetry" },
                    body = raw.take(220),
                    metrics = metrics,
                    isLiveIndicator = !isError,
                    isError = isError
                )
            }

            name == "play_youtube" || name.contains("music") -> JarvisHudCardData(
                id = id,
                type = JarvisHudCardType.MEDIA,
                title = args["query"]?.takeIf { it.isNotBlank() } ?: "Media Control",
                subtitle = chatNotice.ifBlank { "Playback update" },
                body = raw.take(200),
                isError = isError
            )

            else -> JarvisHudCardData(
                id = id,
                type = JarvisHudCardType.GENERIC_TOOL,
                title = humanizeToolName(name),
                subtitle = chatNotice.ifBlank { if (isError) "Execution error" else "Completed" },
                body = raw.take(220),
                isError = isError
            )
        }
    }

    fun humanizeToolName(rawName: String): String =
        rawName.lowercase()
            .replace("_tool", "")
            .replace('_', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
            .ifBlank { "Command" }

    fun sanitizeAppLabel(pkgName: String): String = when {
        pkgName.contains("whatsapp", true) -> "WhatsApp"
        pkgName.contains("telegram", true) -> "Telegram"
        pkgName.contains("instagram", true) -> "Instagram"
        pkgName.contains("youtube", true) -> "YouTube"
        pkgName.contains("messaging", true) || pkgName.contains("mms", true) -> "Messages"
        pkgName.contains("gm", true) || pkgName.contains("mail", true) -> "Mail"
        else -> pkgName.substringAfterLast('.').replaceFirstChar { it.uppercase() }.ifBlank { "Alert" }
    }

    private fun extractSystemMetrics(raw: String, toolName: String): List<JarvisHudMetric> = buildList {
        val batVal = (BATTERY_REGEX.find(raw) ?: if (toolName == "get_battery") PERCENT_REGEX.find(raw) else null)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (batVal != null && batVal in 0..100) {
            add(JarvisHudMetric("BAT", "$batVal%", batVal / 100f, isAlert = batVal <= 15))
        }
        TEMP_C_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { temp ->
            add(JarvisHudMetric("TMP", "${temp.toInt()}°C", ((temp - 20f) / 40f).coerceIn(0.05f, 1f), isAlert = temp >= 40f))
        }
        RAM_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { ram ->
            if (ram in 0..100) add(JarvisHudMetric("RAM", "$ram%", ram / 100f, isAlert = ram >= 88))
        }
        STORAGE_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { sto ->
            if (sto in 0..100) add(JarvisHudMetric("DISK", "$sto%", sto / 100f, isAlert = sto >= 90))
        }
    }

    private val SILENT_TOOLS = setOf(
        "list_overlay_styles",
        "list_edge_styles",
        "remember",
        "list_memories",
        "search_past_sessions"
    )

    private val SYSTEM_TOOLS = setOf(
        "get_battery",
        "get_device_info",
        "get_storage_info",
        "get_network_info",
        "smart_thermal_cooling_guard",
        "get_wifi_status",
        "set_wifi",
        "get_bluetooth_status",
        "set_bluetooth",
        "get_brightness",
        "set_brightness",
        "get_dnd_status",
        "set_dnd",
        "set_volume",
        "set_stream_volume",
        "audio_routing_and_bt_info",
        "set_torch",
        "get_time"
    )

    private val SYSTEM_TOOL_LABELS = mapOf(
        "get_battery" to "Power Core",
        "get_device_info" to "System Telemetry",
        "get_storage_info" to "Storage Matrix",
        "get_network_info" to "Network Telemetry",
        "smart_thermal_cooling_guard" to "Thermal Guard",
        "get_wifi_status" to "Wi-Fi Link",
        "set_wifi" to "Wi-Fi Control",
        "get_bluetooth_status" to "Bluetooth Link",
        "set_bluetooth" to "Bluetooth Control",
        "get_brightness" to "Display Optics",
        "set_brightness" to "Display Optics",
        "get_dnd_status" to "Focus Shield",
        "set_dnd" to "Focus Shield",
        "set_volume" to "Audio Output",
        "set_stream_volume" to "Audio Output",
        "audio_routing_and_bt_info" to "Audio Routing",
        "set_torch" to "Torch Emitter",
        "get_time" to "Chronometer"
    )
}

/**
 * Pure-JVM state snapshot for the Two-Layer Ghost Pass-Through architecture.
 * Invariant: when Ghost Mode is enabled, the main card is non-touchable while the
 * separate mini unlock pill stays visible and touchable so the user is NEVER locked out.
 */
data class JarvisHudGhostState(
    val isGhostEnabled: Boolean = false,
    val mainCardTouchable: Boolean = true,
    val unlockPillVisible: Boolean = false,
    val unlockPillTouchable: Boolean = false
)

/**
 * Pure-JVM helpers for click-through floating HUD window layout, Ghost unlock,
 * source chip deduplication & 8-image dot carousel invariants.
 */
object JarvisHudFloatingLayoutHelper {
    const val MAX_CAROUSEL_IMAGES = 8
    const val MAX_SOURCE_CHIPS = 3
    const val MIN_FLOATING_GLASS_OPACITY = 0.88f
    const val IMAGE_STAGE_OPAQUE_HEX = 0xFF04070EL

    fun resolveGhostState(ghostEnabled: Boolean): JarvisHudGhostState =
        if (ghostEnabled) {
            JarvisHudGhostState(
                isGhostEnabled = true,
                mainCardTouchable = false,
                unlockPillVisible = true,
                unlockPillTouchable = true
            )
        } else {
            JarvisHudGhostState(
                isGhostEnabled = false,
                mainCardTouchable = true,
                unlockPillVisible = false,
                unlockPillTouchable = false
            )
        }

    fun isGhostUnlockVoiceCommand(raw: String?): Boolean {
        val clean = raw?.trim()?.lowercase()?.replace(Regex("[^a-z0-9 ]+"), " ")
            ?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (clean.isEmpty()) return false
        return listOf(
            "ghost off",
            "ghost mode off",
            "hud unlock",
            "unlock hud",
            "unlock overlay",
            "disable ghost",
            "turn off ghost"
        ).any { clean.contains(it) }
    }

    fun effectiveFloatingGlassOpacity(requested: Float): Float =
        requested.coerceIn(MIN_FLOATING_GLASS_OPACITY, 0.96f)

    fun dedupeSourceChips(
        sources: List<SearchSourceLink>,
        maxCount: Int = MAX_SOURCE_CHIPS
    ): List<SearchSourceLink> {
        val seenDomains = LinkedHashSet<String>()
        val result = mutableListOf<SearchSourceLink>()
        for (src in sources) {
            val cleanUrl = src.url.trim()
            if (!cleanUrl.startsWith("https://", ignoreCase = true) && !cleanUrl.startsWith("http://", ignoreCase = true)) continue
            val dom = JarvisHudCardClassifier.extractDomain(cleanUrl).lowercase()
            if (dom.isBlank() || dom == "vertexaisearch.cloud.google.com") continue
            if (seenDomains.add(dom)) {
                result += src.copy(title = dom, url = cleanUrl)
                if (result.size >= maxCount) break
            }
        }
        return result
    }

    fun dotIndicatorCount(imageCount: Int): Int =
        if (imageCount <= 1) 0 else imageCount.coerceAtMost(MAX_CAROUSEL_IMAGES)

    fun shouldUseFullScreenFlags(mode: JarvisHudDisplayMode): Boolean =
        mode == JarvisHudDisplayMode.FULL_SCREEN_JARVIS

    fun computeFloatingWidthPx(
        screenWidthPx: Int,
        size: JarvisHudCardSize,
        maxWidthPx: Int = Int.MAX_VALUE
    ): Int {
        val safeScreen = screenWidthPx.coerceAtLeast(1)
        val raw = (safeScreen * size.widthFraction).toInt()
        return raw.coerceIn(minOf(240, safeScreen), minOf(safeScreen, maxWidthPx.coerceAtLeast(1)))
    }

    fun clampWindowPosition(
        x: Int,
        y: Int,
        viewWidthPx: Int,
        viewHeightPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int,
        marginPx: Int = 0,
        topInsetPx: Int = 0
    ): Pair<Int, Int> {
        val maxX = (screenWidthPx - viewWidthPx - marginPx).coerceAtLeast(marginPx)
        val maxY = (screenHeightPx - viewHeightPx - marginPx).coerceAtLeast(topInsetPx)
        return x.coerceIn(marginPx, maxX) to y.coerceIn(topInsetPx, maxY)
    }
}
