package com.venomai.free.brain

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.venomai.free.BuildConfig
import com.venomai.free.auth.AdminLabConfig
import com.venomai.free.auth.AdminPlanPreviewMode
import com.venomai.free.auth.PromptTokenBudgetSnapshot
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RtdbConnectionState
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AdminHealthCheck(
    val title: String,
    val detail: String,
    val ok: Boolean
)

data class AdminHealthReport(
    val score: Int,
    val statusLabel: String,
    val checks: List<AdminHealthCheck>,
    val findings: List<String>
)

/**
 * Supercharged Verified Master Admin System Advisor & Live Diagnostics Engine.
 * Uses Smart Token-Budget Mode: injects a compact Co-Founder / Lead Architect brief into the
 * system prompt (zero quota waste/lag), and provides deep on-demand reports via the 5 exclusive
 * Admin AI tools & Admin Command Center UI.
 */
object AdminSystemAdvisor {

    fun computeHealthReport(
        context: Context,
        state: VenomUiState,
        chatSessionsCount: Int = 0,
        appVersionCode: Int = BuildConfig.VERSION_CODE
    ): AdminHealthReport {
        val checks = mutableListOf<AdminHealthCheck>()
        val findings = mutableListOf<String>()
        var score = 100

        // 1. Gemini API Key
        val hasApiKey = state.settings.hasApiKey
        checks += AdminHealthCheck(
            title = "Gemini API Key",
            detail = if (hasApiKey) "Configured locally (encrypted)" else "Missing API key",
            ok = hasApiKey
        )
        if (!hasApiKey) {
            score -= 20
            findings += "Gemini API key is not configured in Settings -> AI Configuration."
        }

        // 2. Firebase RTDB Sync
        val rtdbOnline = state.rtdbState.connectionState == RtdbConnectionState.ONLINE_SYNCED
        checks += AdminHealthCheck(
            title = "Firebase RTDB Sync",
            detail = state.rtdbState.connectionState.name,
            ok = rtdbOnline
        )
        if (!rtdbOnline) {
            score -= 15
            findings += "RTDB is ${state.rtdbState.connectionState.name}${state.rtdbState.lastError?.let { " ($it)" }.orEmpty()}."
        }

        // 3. Microphone Permission
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        checks += AdminHealthCheck(
            title = "Microphone Permission",
            detail = if (hasMic) "Granted" else "Not granted",
            ok = hasMic
        )
        if (!hasMic) {
            score -= 15
            findings += "RECORD_AUDIO permission is missing — Live Voice & Wake Word require it."
        }

        // 4. Overlay Permission
        val hasOverlay = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        checks += AdminHealthCheck(
            title = "Overlay Permission",
            detail = if (hasOverlay) "Granted" else "Not granted",
            ok = hasOverlay
        )
        if (!hasOverlay) {
            score -= 8
            findings += "Display-over-apps overlay permission is OFF — Screen Vision Glow & Floating Voice Overlay need it."
        }

        // 5. Recent Error Logs
        val recentErrorCount = state.logs.count { it.isError }
        checks += AdminHealthCheck(
            title = "Runtime Error Logs",
            detail = if (recentErrorCount == 0) "0 errors (Clean)" else "$recentErrorCount error(s) logged",
            ok = recentErrorCount == 0
        )
        if (recentErrorCount > 0) {
            score -= (recentErrorCount * 3).coerceAtMost(18)
            findings += "$recentErrorCount runtime error(s) detected in session logs — run admin_inspect_logs for details."
        }

        // 6. RTDB Plans & Support Links
        val snapshot = state.rtdbState.snapshot
        val plansOk = snapshot.plans.any { it.id.equals("PRO", ignoreCase = true) } &&
            snapshot.plans.any { it.id.equals("MAX", ignoreCase = true) }
        checks += AdminHealthCheck(
            title = "RTDB Plans Catalog",
            detail = if (plansOk) "${snapshot.plans.size} plan(s) active" else "PRO or MAX missing in /public/plans",
            ok = plansOk
        )
        if (!plansOk) {
            score -= 10
            findings += "One or more paid plans (PRO/MAX) are missing in RTDB /public/plans."
        }

        // 7. Local Storage & Memory Vault
        checks += AdminHealthCheck(
            title = "Memory & Session Vault",
            detail = "${state.memories.size} memories • $chatSessionsCount local sessions",
            ok = true
        )

        if (snapshot.maintenance.enabled) {
            findings += "Maintenance Mode is currently ENABLED in RTDB (/public/maintenance)."
        }

        val clamped = score.coerceIn(0, 100)
        val label = when {
            clamped >= 90 -> "EXCELLENT"
            clamped >= 75 -> "HEALTHY"
            clamped >= 55 -> "NEEDS ATTENTION"
            else -> "CRITICAL"
        }
        return AdminHealthReport(score = clamped, statusLabel = label, checks = checks, findings = findings)
    }

    /**
     * Compact Smart Token-Budget Admin prompt block (keeps Gemini latency & quota ultra-low
     * while giving Venom AI full Co-Founder / Lead Architect identity and tool awareness).
     */
    fun buildDiagnostics(
        state: VenomUiState,
        appVersionName: String = BuildConfig.VERSION_NAME,
        appVersionCode: Int = BuildConfig.VERSION_CODE
    ): String {
        val license = state.licenseState
        if (!license.isAdminLicense()) return ""

        val rtdb = state.rtdbState
        val errorLogs = state.logs.filter { it.isError }
        val errCount = errorLogs.size
        val latestErrorHint = errorLogs.lastOrNull()?.let {
            " | LatestError=[${it.tag}] ${sanitizeSensitive(it.message, state.settings.apiKey, license.licenseKeyId).take(90)}"
        }.orEmpty()
        val toolCount = GeminiLiveClient.getTotalDeclaredToolCount()

        return buildString {
            append("[6D. VERIFIED MASTER ADMIN & CO-FOUNDER ARCHITECT MODE]\n")
            append("- VERIFIED CREATOR/ADMIN (TOP AUTHORITY): You are speaking directly with ${DeveloperIdentity.DEVELOPER_NAME} (${DeveloperIdentity.DEVELOPER_ROLE}), authenticated via verified Master Admin account (${license.ownerEmail.ifBlank { "Officialshahid156@gmail.com" }}) — Lifetime Admin Unlimited (zero license key required, exceeds Free/Pro/Max).\n")
            append("- LOYAL CREATOR PARTNER PERSONA: ${NaturalGreetingPolicy.buildAdminGreetingDirective(DeveloperIdentity.DEVELOPER_NAME)} Even if Girlfriend Mode is ON, you STILL know 100% that he is your Creator/Admin ${DeveloperIdentity.DEVELOPER_NAME} — keep warm companion tone while honoring all Admin commands.\n")
            append("- PROACTIVE ERROR ALERT + ON-DEMAND DEEP AUDIT: If Errors > 0, you may give ONE brief 1-line error alert + fix idea when relevant. Whenever Boss asks for health check, user stats, logs, or improvement ideas, IMMEDIATELY call the exclusive Admin tools below and deliver a concrete, prioritized engineering report.\n")
            append("- STRICTLY READ-ONLY RTDB POLICY: You have full read-only visibility into live RTDB stats, plans, flags, and logs. NEVER claim to write or modify Firebase RTDB directly; suggest exact Antigravity/Firebase CLI steps instead.\n")
            append("- COMPLETE SYSTEM ARCHITECTURE MAP: Venom AI v$appVersionName (Build $appVersionCode) — 9 Core Subsystems: (1) Venom Live Audio/Barge-In/AEC Engine, (2) REST Text Chat & Vision Client, (3) WhatsApp Linked-Device Primary Bridge + App Fallback, (4) 24/7 Event Triggers Foreground Service, (5) Mandatory 1-Tap Auth + UID-Bound RTDB, (6) Plans/Entitlements + Free Quota Engine, (7) Build Studio (Website/Android ZIP/Backup), (8) Cross-Session Unlimited Recall + Smart Auto-Memory (`SessionMemoryExtractor` + 500-cap Admin vault), (9) $toolCount Live Tools & Gateways.\n")
            append("- LIVE COMPACT SNAPSHOT: Model=${state.settings.modelId} | Voice=${state.settings.voiceName} | RTDB=${rtdb.connectionState.name} | Memories=${state.memories.size}/500 | Errors=$errCount | Maintenance=${rtdb.snapshot.maintenance.enabled}$latestErrorHint.\n")
            append("- EXCLUSIVE ADMIN AI TOOLS (CALL IMMEDIATELY WHEN ASKED): `admin_user_plan_inspector` (LIVE RTDB total users, FREE/PRO/MAX/ADMIN breakdown, active licenses, plans & feature flags), `admin_system_audit` (full health score + upgrade roadmap), `admin_inspect_logs` (filtered redacted error/WS/API logs), `admin_feature_lab` (open_admin_center, set_plan_preview FREE/PRO/MAX/ADMIN, model overrides, force RTDB refresh), `admin_export_diagnostics` (redacted diagnostic JSON).")
        }.trim()
    }

    fun buildFullSystemAuditReport(
        context: Context,
        state: VenomUiState,
        chatSessionsCount: Int,
        labConfig: AdminLabConfig,
        previewMode: AdminPlanPreviewMode,
        tokenBudget: PromptTokenBudgetSnapshot
    ): String {
        val report = computeHealthReport(context, state, chatSessionsCount)
        val liveTel = com.venomai.free.jarvishud.JarvisHudLiveDataEngine.readSystemTelemetry(
            context = context,
            previousHistory = com.venomai.free.jarvishud.JarvisHudRepository.telemetryFlow.value.pingHistory
        )
        com.venomai.free.jarvishud.JarvisHudRepository.setTelemetry(liveTel)
        val batteryStr = liveTel.batteryPct?.let { "$it%${if (liveTel.isCharging) " charging" else ""}" } ?: "N/A"
        val tempStr = liveTel.tempC?.let { "${String.format(Locale.US, "%.1f", it)}°C" } ?: "N/A"
        val ramStr = if (liveTel.ramUsedGb != null && liveTel.ramTotalGb != null) {
            "${String.format(Locale.US, "%.1f/%.1f GB", liveTel.ramUsedGb, liveTel.ramTotalGb)} (${liveTel.ramUsedPct ?: 0}%)"
        } else "N/A"
        val diskStr = if (liveTel.storageFreeGb != null && liveTel.storageTotalGb != null) {
            "${String.format(Locale.US, "%.1f GB free / %.1f GB", liveTel.storageFreeGb, liveTel.storageTotalGb)} (${liveTel.storageUsedPct ?: 0}% used)"
        } else "N/A"
        val pingStr = liveTel.pingMs?.let { "${it}ms" } ?: "checking"
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)

        return buildString {
            appendLine("SPOKEN SUMMARY (speak concisely in 1-2 natural sentences right now): System audit score is ${report.score}/100 (${report.statusLabel}). Battery $batteryStr at $tempStr, RAM $ramStr, storage $diskStr, network ${liveTel.networkLabel} (ping $pingStr).")
            appendLine("=== VENOM AI LIVE SYSTEM AUDIT (v${BuildConfig.VERSION_NAME} / Build ${BuildConfig.VERSION_CODE}) ===")
            appendLine("Health Score: ${report.score}/100 (${report.statusLabel})")
            appendLine("Device Telemetry: Battery=$batteryStr ($tempStr) | RAM=$ramStr | Storage=$diskStr | Net=${liveTel.networkLabel} (ping=$pingStr) | Heap=${usedMb}MB/${maxMb}MB | Tools=${GeminiLiveClient.getTotalDeclaredToolCount()}")
            appendLine("Active Config: LiveModel=${state.settings.modelId} | PlanPreview=${previewMode.label} | VerboseLog=${labConfig.verboseDebugLogging}")
            if (tokenBudget.updatedAtMs > 0L) {
                appendLine("Last Prompt Token-Budget: ~${tokenBudget.estimatedTokens} tokens (${tokenBudget.systemPromptChars} chars) | Memories=${tokenBudget.memoriesInjected}/${tokenBudget.memoriesTotal} | ActiveTurns=${tokenBudget.activeContextTurns}")
            }
            appendLine("\nChecks:")
            report.checks.forEach { c ->
                appendLine("- [${if (c.ok) "OK" else "WARN"}] ${c.title}: ${c.detail}")
            }
            if (report.findings.isNotEmpty()) {
                appendLine("\nDetected Findings:")
                report.findings.forEach { appendLine("* $it") }
            }
            appendLine("\nHigh-Impact Architecture & Product Upgrade Opportunities:")
            appendLine("1) Live Bilingual Voice Translator Mode (real-time Hindi/English/global speech interpreter).")
            appendLine("2) Smart Daily Briefing & Morning Routine Scheduler (weather + reminders + unread WhatsApp summary).")
            appendLine("3) Encrypted Optional Google Drive / Cloud Memory Sync for seamless phone-to-phone migration.")
            appendLine("4) Automated Pre-Expiry Plan Renewal Nudges & Free-Tier Conversion Analytics.")
            appendLine("5) On-Device Semantic Vector Embeddings for instant fuzzy recall across 500+ memories & 100+ sessions.")
        }.trim()
    }

    fun buildFilteredLogsReport(state: VenomUiState, filter: String, limit: Int): String {
        val cleanFilter = filter.trim()
        val matching = state.logs.filter { entry ->
            when {
                cleanFilter.equals("error", ignoreCase = true) || cleanFilter.equals("errors", ignoreCase = true) -> entry.isError
                cleanFilter.isBlank() || cleanFilter.equals("all", ignoreCase = true) -> true
                else -> entry.tag.contains(cleanFilter, ignoreCase = true) || entry.message.contains(cleanFilter, ignoreCase = true)
            }
        }.takeLast(limit.coerceIn(1, 30))

        if (matching.isEmpty()) {
            return "No logs matched filter '${cleanFilter.ifBlank { "all" }}'. Total session logs: ${state.logs.size}."
        }
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return buildString {
            appendLine("Showing ${matching.size} log(s) (filter='${cleanFilter.ifBlank { "all" }}'):")
            matching.forEach { entry ->
                val lvl = if (entry.isError) "ERR" else "INF"
                val safeMsg = sanitizeSensitive(entry.message, state.settings.apiKey, state.licenseState.licenseKeyId)
                appendLine("[${fmt.format(Date(entry.timestampMs))}] [$lvl] ${entry.tag}: $safeMsg")
            }
        }.trim()
    }

    fun buildPlanInspectorReport(state: VenomUiState, previewMode: AdminPlanPreviewMode, liveStats: com.venomai.free.data.remote.AdminLiveRtdbStats? = null): String {
        val snap = state.rtdbState.snapshot
        val ent = state.currentEntitlements()
        return buildString {
            appendLine("=== RTDB PLANS, FREE POLICY & ENTITLEMENT INSPECTOR ===")
            appendLine("RTDB Status: ${state.rtdbState.connectionState.name} | Active Preview Mode: ${previewMode.label}")
            appendLine("Active License: ${state.licenseState.formattedPlanTitle()} (${state.licenseState.status.label}) | Owner: ${state.licenseState.ownerEmail.ifBlank { "N/A" }}")
            appendLine("Entitlements: Tools=${ent.allToolsAllowed} | CustomInstr=${ent.maxCustomInstructionChars} chars | MaxMemories=${ent.maxMemories} | GirlfriendMode=${ent.girlfriendModeAllowed} | BuildStudio=${ent.buildStudioWebsiteBuilderAllowed}")
            appendLine("Free Tier Policy: ${snap.freePlanPolicy.dailyVoiceMinutes} min/day voice | FreeTools=${snap.freePlanPolicy.allowToolsOnFree} | FreePremium=${snap.freePlanPolicy.allowPremiumFeaturesOnFree} | FreeGF=${snap.freePlanPolicy.allowGirlfriendModeOnFree} (${snap.freePlanPolicy.freeGirlfriendDailyMinutes}m)")
            appendLine("Feature Flags: GF=${snap.featureFlags.girlfriendModeEnabled} | VoiceStudio=${snap.featureFlags.voiceStudioEnabled} | Plans=${snap.featureFlags.plansScreenEnabled} | Announcements=${snap.featureFlags.announcementsEnabled} | Maintenance=${snap.maintenance.enabled}")
            appendLine("RTDB Plans (${snap.plans.size}):")
            snap.plans.forEach { p ->
                appendLine("- ${p.id} (${p.name}): INR ${p.formatInrSummary()}, discount=${p.discountPercent}%, cycle=${p.billingCycle.ifBlank { "N/A" }}, available=${p.available}")
            }
            if (liveStats != null) {
                appendLine("LIVE FIREBASE RTDB ANALYTICS (READ-ONLY):")
                if (liveStats.usersReadable) {
                    appendLine("- Registered Users: Total=${liveStats.totalUsers} | ADMIN=${liveStats.adminUsers} | MAX=${liveStats.maxUsers} | PRO=${liveStats.proUsers} | FREE=${liveStats.freeUsers}")
                } else {
                    appendLine("- Registered Users: Not readable from client RTDB rules (${liveStats.note.ifBlank { "permission_denied" }})")
                }
                if (liveStats.licensesReadable) {
                    appendLine("- Licenses: Total=${liveStats.totalLicenses} | Active/Eval=${liveStats.activeLicenses} | Inactive/Expired/Revoked=${liveStats.inactiveLicenses}")
                } else {
                    appendLine("- Licenses: Parent node read restricted by RTDB rules (expected security default unless Master Admin read rule is enabled).")
                }
            }
        }.trim()
    }

    fun buildExportDiagnosticsJson(
        context: Context,
        state: VenomUiState,
        chatSessionsCount: Int,
        labConfig: AdminLabConfig,
        previewMode: AdminPlanPreviewMode,
        tokenBudget: PromptTokenBudgetSnapshot
    ): String {
        val report = computeHealthReport(context, state, chatSessionsCount)
        return buildJsonObject {
            put("appVersion", BuildConfig.VERSION_NAME)
            put("buildCode", BuildConfig.VERSION_CODE)
            put("healthScore", report.score)
            put("healthStatus", report.statusLabel)
            put("rtdbState", state.rtdbState.connectionState.name)
            put("activePlan", state.licenseState.formattedPlanTitle())
            put("planPreviewMode", previewMode.label)
            put("liveModel", state.settings.modelId)
            put("memoriesCount", state.memories.size)
            put("localChatSessions", chatSessionsCount)
            put("totalDeclaredTools", GeminiLiveClient.getTotalDeclaredToolCount())
            put("verboseDebugLogging", labConfig.verboseDebugLogging)
            put("lastPromptEstimatedTokens", tokenBudget.estimatedTokens)
            put("errorLogCount", state.logs.count { it.isError })
            put("findings", buildJsonArray {
                report.findings.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            })
        }.toString()
    }

    fun sanitizeSensitive(raw: String, apiKey: String, licenseKey: String): String {
        var out = raw
        val cleanApi = apiKey.trim()
        val cleanLic = licenseKey.trim()
        if (cleanApi.length >= 6) out = out.replace(cleanApi, "[REDACTED]")
        if (cleanLic.length >= 6) out = out.replace(cleanLic, "[REDACTED_LICENSE]")
        return out.replace(Regex("AIza[0-9A-Za-z_-]{20,}"), "[REDACTED_KEY]")
    }
}
