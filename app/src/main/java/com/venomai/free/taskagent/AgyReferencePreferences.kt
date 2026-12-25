package com.venomai.free.taskagent

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale

enum class AgyColorScheme(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(raw: String?): AgyColorScheme =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}

enum class AgyLogoVariant(val id: String, val label: String, val subtitle: String) {
    FULL_COLOR("full_color", "Full color", "Signature Venom gradient"),
    ZENITH("zenith", "Zenith", "Minimal high-contrast ring"),
    GRAPHITE("graphite", "Graphite", "Subtle slate metallic");

    companion object {
        fun fromId(raw: String?): AgyLogoVariant =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: FULL_COLOR
    }
}

enum class AgyToolPermission(
    val wireValue: String,
    val label: String,
    val subtitle: String,
    val agyMode: String
) {
    PROCEED_IN_SANDBOX(
        wireValue = "proceed-in-sandbox",
        label = "Proceed in sandbox",
        subtitle = "Auto-run safe workspace edits inside sandbox",
        agyMode = "accept-edits"
    ),
    STRICT(
        wireValue = "strict",
        label = "Strict (ask every time)",
        subtitle = "Ask confirmation before edits or shell commands",
        agyMode = "plan"
    );

    companion object {
        fun fromWire(raw: String?): AgyToolPermission = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "strict", "plan", "ask" -> STRICT
            else -> PROCEED_IN_SANDBOX
        }
    }
}

data class QuotaRingData(
    val title: String,
    val remainingPercent: Int?,
    val resetText: String,
    val rawDetail: String
)

object AgyReferencePreferences {
    private const val PREFS_NAME = "venom_agy_reference_prefs"
    private const val KEY_COLOR_SCHEME = "color_scheme"
    private const val KEY_LOGO_VARIANT = "logo_variant"
    private const val KEY_TOOL_PERMISSION = "tool_permission"
    private const val KEY_RECENT_PROJECTS = "recent_projects_csv"

    private val _colorScheme = MutableStateFlow(AgyColorScheme.SYSTEM)
    val colorSchemeFlow: StateFlow<AgyColorScheme> = _colorScheme.asStateFlow()

    private val _logoVariant = MutableStateFlow(AgyLogoVariant.FULL_COLOR)
    val logoVariantFlow: StateFlow<AgyLogoVariant> = _logoVariant.asStateFlow()

    private val _toolPermission = MutableStateFlow(AgyToolPermission.PROCEED_IN_SANDBOX)
    val toolPermissionFlow: StateFlow<AgyToolPermission> = _toolPermission.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureLoaded(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _colorScheme.value = AgyColorScheme.fromId(prefs.getString(KEY_COLOR_SCHEME, AgyColorScheme.SYSTEM.id))
            _logoVariant.value = AgyLogoVariant.fromId(prefs.getString(KEY_LOGO_VARIANT, AgyLogoVariant.FULL_COLOR.id))
            val savedPerm = AgyToolPermission.fromWire(prefs.getString(KEY_TOOL_PERMISSION, AgyToolPermission.PROCEED_IN_SANDBOX.wireValue))
            // True 2-way sync: read toolPermission back from ~/.gemini/antigravity-cli/settings.json if present
            val diskPerm = runCatching {
                val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
                    ?: context.applicationContext.filesDir.absolutePath
                val sf = File(home, ".gemini/antigravity-cli/settings.json")
                if (sf.exists()) readToolPermissionFromSettingsJson(sf.readText(StandardCharsets.UTF_8)) else null
            }.getOrNull()
            _toolPermission.value = diskPerm ?: savedPerm
            initialized = true
        }
    }

    fun setColorScheme(context: Context, scheme: AgyColorScheme) {
        _colorScheme.value = scheme
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_COLOR_SCHEME, scheme.id).apply()
    }

    fun setLogoVariant(context: Context, variant: AgyLogoVariant) {
        _logoVariant.value = variant
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOGO_VARIANT, variant.id).apply()
    }

    fun setToolPermission(context: Context, permission: AgyToolPermission) {
        _toolPermission.value = permission
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_TOOL_PERMISSION, permission.wireValue).apply()
        // Sync to ~/.gemini/antigravity-cli/settings.json safely on background IO caller
        runCatching {
            val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
                ?: context.applicationContext.filesDir.absolutePath
            val settingsFile = File(home, ".gemini/antigravity-cli/settings.json")
            settingsFile.parentFile?.mkdirs()
            val existing = if (settingsFile.exists()) settingsFile.readText(StandardCharsets.UTF_8) else "{}"
            val updated = mergeToolPermissionIntoSettingsJson(existing, permission)
            settingsFile.writeText(updated, StandardCharsets.UTF_8)
        }
    }

    fun loadRecentProjects(context: Context): List<String> {
        val raw = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_PROJECTS, "").orEmpty()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8)
    }

    fun recordRecentProject(context: Context, path: String) {
        val clean = path.trim()
        if (clean.isEmpty()) return
        val merged = (listOf(clean) + loadRecentProjects(context)).distinct().take(8)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_RECENT_PROJECTS, merged.joinToString("\n")).apply()
    }

    /**
     * Pure-Kotlin JSON reader so external CLI edits to ~/.gemini/antigravity-cli/settings.json
     * are reflected accurately on load.
     */
    fun readToolPermissionFromSettingsJson(rawJson: String): AgyToolPermission? {
        return runCatching {
            val t = rawJson.trim()
            if (!t.startsWith("{")) return@runCatching null
            val obj = Json.parseToJsonElement(t).jsonObject
            val raw = (obj["toolPermission"] as? JsonPrimitive)?.content ?: return@runCatching null
            AgyToolPermission.fromWire(raw)
        }.getOrNull()
    }

    /**
     * Pure-Kotlin JSON merge (kotlinx.serialization) so updating toolPermission works
     * identically on Android and JVM unit tests without wiping existing CLI settings.
     */
    fun mergeToolPermissionIntoSettingsJson(existingJson: String, permission: AgyToolPermission): String {
        val json = Json { prettyPrint = true }
        val baseObj: JsonObject = runCatching {
            val t = existingJson.trim()
            if (t.startsWith("{")) json.parseToJsonElement(t).jsonObject else buildJsonObject {}
        }.getOrDefault(buildJsonObject {})
        val merged = buildJsonObject {
            baseObj.forEach { (k, v) ->
                if (k != "toolPermission") put(k, v)
            }
            put("toolPermission", JsonPrimitive(permission.wireValue))
        }
        return json.encodeToString(JsonObject.serializer(), merged)
    }

    fun resolveGreetingForHour(hourOfDay: Int, displayName: String): String {
        val name = displayName.trim().ifBlank { "Creator" }
        val prefix = when (hourOfDay) {
            in 5..11 -> "Morning"
            in 12..16 -> "Afternoon"
            else -> "Evening"
        }
        return "$prefix, $name"
    }

    fun currentGreeting(accountEmail: String?): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return resolveGreetingForHour(hour, resolveDisplayName(accountEmail))
    }

    fun resolveDisplayName(accountEmail: String?): String {
        val clean = accountEmail.orEmpty().trim()
        if (clean.isBlank()) return "Creator"
        val localPart = clean.substringBefore('@')
            .split('.', '_', '-', '+')
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
        return if (localPart.isBlank()) "Creator"
        else localPart.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    fun extractProjectName(workspaceDir: String?): String {
        val clean = workspaceDir.orEmpty().trim().trimEnd('/')
        if (clean.isEmpty()) return "No project"
        return clean.substringAfterLast('/').ifBlank { "No project" }
    }

    /**
     * Honest Quota Ring parser: returns NULL (displayed as "Unavailable") if CLI did not return
     * real Weekly / Five Hour quota numbers — ZERO fake placeholder percentages.
     */
    fun parseQuotaRingMetrics(metrics: List<AgyQuotaMetric>): Pair<QuotaRingData?, QuotaRingData?> {
        fun matchRing(keywords: List<String>, title: String): QuotaRingData? {
            val m = metrics.firstOrNull { metric ->
                val hay = "${metric.label} ${metric.valueText}".lowercase(Locale.ROOT)
                keywords.any { hay.contains(it) }
            } ?: return null
            val rawText = "${m.label} ${m.valueText}".lowercase(Locale.ROOT)
            val explicitPct = Regex("(\\d{1,3})\\s*%").find(m.valueText)?.groupValues?.get(1)?.toIntOrNull()
                ?: m.percent
            val isRemaining = (rawText.contains("remaining") || rawText.contains("left") || rawText.contains("available")) &&
                !rawText.contains("used")
            val remPct = explicitPct?.coerceIn(0, 100)?.let { if (isRemaining) it else (100 - it).coerceIn(0, 100) }
            val reset = Regex("(reset[s]?\\s*(?:in|at)?\\s*[^|,;]+)", RegexOption.IGNORE_CASE)
                .find(m.valueText)?.groupValues?.get(1)?.trim().orEmpty()
            return QuotaRingData(
                title = title,
                remainingPercent = remPct,
                resetText = reset,
                rawDetail = m.valueText
            )
        }

        val weekly = matchRing(listOf("week", "7d", "7-day"), "Weekly Limit Remaining")
        val fiveHour = matchRing(listOf("5h", "5-hour", "five hour", "5 hour", "hour"), "Five Hour Limit Remaining")
        return weekly to fiveHour
    }
}

/**
 * Lightweight deep-link bridge so "All Permissions" / Usage / Appearance actions jump straight
 * to the exact TaskAgentSettingsScreen sub-page without modifying VenomViewModel.kt.
 */
object AgyStudioNavBridge {
    @Volatile
    private var pendingPageName: String? = null

    fun requestPage(pageName: String) {
        pendingPageName = pageName
    }

    fun consumePendingPage(): String? {
        val next = pendingPageName
        pendingPageName = null
        return next
    }
}
