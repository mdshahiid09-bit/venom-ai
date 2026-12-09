package com.venomai.free.brain

import com.venomai.free.BuildConfig
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RtdbConnectionState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Builds a strictly factual, real-time Admin identity, live system diagnostics,
 * and feature roadmap advisor block when an Admin Unlimited license is active.
 */
object AdminSystemAdvisor {

    fun buildDiagnostics(
        state: VenomUiState,
        appVersionName: String = BuildConfig.VERSION_NAME,
        appVersionCode: Int = BuildConfig.VERSION_CODE
    ): String {
        val license = state.licenseState
        if (!license.isAdminLicense()) return ""

        val rtdb = state.rtdbState
        val snapshot = rtdb.snapshot
        val findings = mutableListOf<String>()

        if (rtdb.connectionState != RtdbConnectionState.ONLINE_SYNCED) {
            findings += "RTDB connection is ${rtdb.connectionState.name}${rtdb.lastError?.let { " ($it)" }.orEmpty()} — Admin config sync may be stale until online."
        }

        if (snapshot.maintenance.enabled) {
            findings += "Maintenance Mode is currently ENABLED in RTDB (/public/maintenance); regular users are locked while your Admin session is bypassed."
        }

        val support = snapshot.supportLinks
        val missingSupport = buildList {
            if (support.whatsappUrl.isBlank()) add("whatsappUrl")
            if (support.instagramUrl.isBlank()) add("instagramUrl")
            if (support.telegramUrl.isBlank()) add("telegramUrl")
            if (support.supportEmail.isBlank()) add("supportEmail")
        }
        if (missingSupport.isNotEmpty()) {
            findings += "Missing /public/support contact fields (${missingSupport.joinToString(", ")}) — add them in Admin Panel Plans tab so Buy Plan buttons display properly."
        }

        val proPlan = snapshot.plans.firstOrNull { it.id.equals("PRO", ignoreCase = true) }
        val maxPlan = snapshot.plans.firstOrNull { it.id.equals("MAX", ignoreCase = true) }
        if (proPlan == null || maxPlan == null) {
            findings += "One or more paid tiers (PRO/MAX) are missing from RTDB /public/plans — save them in Admin Panel Plans tab."
        } else if (proPlan.priceUsd <= 0.0 || maxPlan.priceUsd <= 0.0) {
            findings += "PRO or MAX priceUsd is 0.0 in RTDB — set live USD price, discountPercent, and usdToInrRate in Admin Panel for BuyPlanScreen conversion."
        }

        val vp = snapshot.versionPolicy
        if (vp.minVersionCode > appVersionCode) {
            findings += "RTDB /public/version_policy minVersionCode (${vp.minVersionCode}) is higher than running Build $appVersionCode — users will be prompted to update."
        } else if (vp.forceUpdate && vp.minVersionCode <= appVersionCode && vp.latestVersionName.isBlank()) {
            findings += "RTDB version_policy has forceUpdate=true with blank latestVersionName — set latestVersionName to avoid policy mismatch."
        }

        val flags = snapshot.featureFlags
        val disabledFlags = buildList {
            if (!flags.girlfriendModeEnabled) add("Girlfriend Mode")
            if (!flags.voiceStudioEnabled) add("Voice Studio")
            if (!flags.plansScreenEnabled) add("Plans Screen")
            if (!flags.announcementsEnabled) add("Announcements")
        }
        if (disabledFlags.isNotEmpty()) {
            findings += "Disabled feature flags in RTDB: ${disabledFlags.joinToString(", ")}."
        }

        if (state.ownerVoiceConfig.ownerLockEnabled && state.enrolledOwners.isEmpty()) {
            findings += "Owner Voice Lock toggle is ON, but 0 enrolled voiceprints exist — enroll an Owner profile in Owner Voice ID."
        }
        val legacyProfiles = state.enrolledOwners.count { it.needsReEnroll() }
        if (legacyProfiles > 0) {
            findings += "$legacyProfiles Owner Voice profile(s) use a legacy embedding version and should be re-enrolled for optimal matching."
        }

        val recentErrors = state.logs
            .filter { it.isError }
            .takeLast(5)
            .map { entry ->
                val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
                "[$time] ${entry.tag}: ${sanitizeSensitive(entry.message, state.settings.apiKey, license.licenseKeyId)}"
            }

        val sb = StringBuilder()
        sb.append("[6D. VERIFIED OWNER / ADMIN SESSION MODE & REAL SYSTEM DIAGNOSTICS]\n")
        sb.append("- VERIFIED ADMIN IDENTITY: You are speaking directly with ${DeveloperIdentity.DEVELOPER_NAME} (${DeveloperIdentity.DEVELOPER_ROLE}), verified holder of ${license.formattedPlanTitle()} (Key: ${license.maskedKeyPreview()}, Validity: ${license.formattedExpiry()}).\n")
        sb.append("- RESPECT & EXECUTIVE PROTOCOL: Address and assist ${DeveloperIdentity.DEVELOPER_NAME} with the highest genuine respect, warmth, loyalty, and precision (e.g. 'Ji ${DeveloperIdentity.DEVELOPER_NAME} Sir' in Hindi/Hinglish or respectful executive tone in English). Acknowledge them naturally as your creator & owner when greeting or advising, without overacting or repeating clichés every turn.\n")
        sb.append("- RUNTIME TELEMETRY SNAPSHOT (LIVE FACTS): App v$appVersionName (Build $appVersionCode) | Model=${state.settings.modelId} | Voice=${state.settings.voiceName} | Loudspeaker=${state.settings.loudspeakerEnabled} | BargeIn=${state.settings.bargeInEnabled} | AEC=${state.telemetry.aecActive}, NS=${state.telemetry.nsActive}, AGC=${state.telemetry.agcActive} | EnrolledOwners=${state.enrolledOwners.size} (Lock=${state.ownerVoiceConfig.ownerLockEnabled}) | RTDB=${rtdb.connectionState.name}.\n")

        if (findings.isEmpty() && recentErrors.isEmpty()) {
            sb.append("- SYSTEM HEALTH AUDIT: CLEAN — 0 active configuration mismatches or runtime errors detected right now.\n")
        } else {
            sb.append("- LIVE DETECTED ISSUES / MISMATCHES (REPORT ONLY REAL ITEMS BELOW WITH CLEAR FIX STEPS):\n")
            findings.forEach { sb.append("  * $it\n") }
            if (recentErrors.isNotEmpty()) {
                sb.append("- RECENT RUNTIME ERROR LOGS:\n")
                recentErrors.forEach { sb.append("  * $it\n") }
            }
        }

        sb.append("- STRICT HONESTY GUARD: Never invent, guess, or exaggerate errors that are not listed above. Only report verified state and tool outcomes.\n")
        sb.append("- FEATURE ROADMAP & UPGRADE ADVISOR (WHEN ASKED FOR SUGGESTIONS / UPGRADES):\n")
        sb.append("  Already Live (do NOT suggest as missing): ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} Device/App/Gateway tools, Real-Time Admin RTDB Sync, Maintenance Lock Screen, Feature Flags, BuyPlan USD/INR Converter, Owner Voice ID v2, Forced OTA Updater.\n")
        sb.append("  High-Value Upgrades to Suggest (explain both User Benefit & Owner Benefit professionally):\n")
        sb.append("  1) Gemini Live Camera & Screen Vision (realtimeInput video frames): Lets users ask questions about objects, error screens, or notes live; strong MAX-plan differentiator.\n")
        sb.append("  2) Voice Alarms, Reminders & Calendar Scheduling: Drives daily morning/evening retention and turns Venom AI into an everyday habit.\n")
        sb.append("  3) Real-Time Bilingual Voice Translator Mode: Live Hindi/English/international speech translation for travelers, students, and professionals.\n")
        sb.append("  4) Encrypted Optional Cloud Memory Sync: Preserves user memory.json safely across phone upgrades.\n")
        sb.append("  5) Localized Hindi/Regional UI Selectors for WhatsApp & YouTube Accessibility: Improves automation reliability on non-English Android system locales.\n")
        sb.append("  6) Pre-Expiry License Renewal Reminder + Admin Free-Quota Analytics: Boosts Free->PRO and PRO->MAX conversions on Spark Free.")

        return sb.toString().trim()
    }

    private fun sanitizeSensitive(raw: String, apiKey: String, licenseKey: String): String {
        var out = raw
        val cleanApi = apiKey.trim()
        val cleanLic = licenseKey.trim()
        if (cleanApi.length >= 6) out = out.replace(cleanApi, "[REDACTED]")
        if (cleanLic.length >= 6) out = out.replace(cleanLic, "[REDACTED_LICENSE]")
        return out.replace(Regex("AIza[0-9A-Za-z_-]{20,}"), "[REDACTED_KEY]")
    }
}
