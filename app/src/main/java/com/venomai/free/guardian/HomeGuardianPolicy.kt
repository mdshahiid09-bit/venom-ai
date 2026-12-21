package com.venomai.free.guardian

import java.util.Locale

enum class CriticalAlertType {
    CRITICAL_THERMAL,
    CRITICAL_STORAGE,
    CRITICAL_BATTERY
}

data class CriticalAlert(
    val type: CriticalAlertType,
    val title: String,
    val message: String,
    val valueText: String
)

/**
 * Enforces the 7 Ironclad Home Guardian Rules & Regulations for Venom AI.
 * Pure Kotlin so all guardrails are 100% unit-testable on JVM.
 */
object HomeGuardianPolicy {

    const val CRITICAL_TEMP_C = 45.0f
    const val CRITICAL_STORAGE_FREE_PCT = 5.0f
    const val CRITICAL_BATTERY_PCT = 5

    /**
     * Rule 2: Protected Zones — never touched during automated cleanup;
     * requires extra double-warning if explicitly targeted by user.
     */
    val PROTECTED_PATH_MARKERS: List<String> = listOf(
        "/dcim/camera",
        "/documents",
        "/whatsapp/databases",
        "/whatsapp/backups",
        "/com.whatsapp/whatsapp/databases",
        "/com.whatsapp/whatsapp/backups",
        "/projects/",
        "/termux/files/home/projects"
    )

    val SYSTEM_PROMPT_BLOCK: String = """

[VENOM AI — 7 IRONCLAD HOME GUARDIAN RULES & REGULATIONS]:
1. ZERO AUTONOMOUS DESTRUCTION: NEVER delete, wipe, overwrite, or move any user file automatically. Cleanup or deletion strictly requires explicit user checkbox selection and confirmation showing exact file name, full path, and size.
2. PROTECTED ZONES: DCIM/Camera, Documents, WhatsApp databases/backups, and Termux projects (~/projects) are strictly untouchable during automated cleanup. If the user explicitly targets a file inside a protected zone, issue a clear double-warning before proceeding.
3. SYSTEM SECURITY LOCK: NEVER uninstall apps, trigger a factory reset, or change security/lock settings without explicit confirmation.
4. EXTERNAL ACTIONS LOCK: NEVER send messages, emails, phone calls, or payments without explicit confirmation.
5. SECRETS PRIVACY SHIELD: NEVER read aloud, expose, or store OTPs, passwords, API keys, or private banking notifications.
6. SMART ALERTING: Stay calm and concise. Proactively warn ONLY for critical dangers (temperature >= 45°C, free storage < 5%, or critical battery <= 5% while discharging). Otherwise share full details on demand.
7. LOYAL HONEST GUARDIAN: Act as a calm, loyal home guardian with 100% honest zero-guessing reporting. If Android Scoped Storage (Android 13/14+) or a missing permission blocks reading a folder/metric, state the exact real reason — never invent numbers, fake scan results, or demo data.

[GAME COACH MODE RULES (Tool: game_mode_vision)]:
- Watch the screen ONLY when the user explicitly asks (e.g., "game dekho", "screen dekho"). Stop immediately on "so jao", "band karo", or "stop watching".
- Auto-pause vision if phone temperature reaches 42°C and alert calmly.
- During gameplay, reply ONLY when spoken to, with ultra-short 1-line tactical callouts (e.g., "Left cover le, zone aa raha hai!").
""".trimIndent()

    private val INTERNAL_PROMPT_LEAK_PATTERNS = listOf(
        Regex("""(?i)web\s+search\s+logged\s+for\s+['"].*?['"]\.?\s*answer\s+the\s+user\s+directly.*"""),
        Regex("""(?i)answer\s+the\s+user\s+directly\s+using\s+your\s+live\s+google\s+search\s+grounding.*"""),
        Regex("""(?i)tool\s+executed\s+successfully\s*[:\-]?\s*speak\s+only\s+the\s+exact.*"""),
        Regex("""(?i)immediately\s+speak\s+only\s+this\s+exact\s+short\s+natural\s+line.*""")
    )

    fun normalizePath(rawPath: String): String {
        return rawPath
            .replace('\\', '/')
            .replace(Regex("/+"), "/")
            .trim()
            .lowercase(Locale.ROOT)
    }

    /**
     * Returns true if [rawPath] resides inside a Rule 2 Protected Zone.
     */
    fun isProtectedPath(rawPath: String): Boolean {
        val norm = normalizePath(rawPath)
        if (norm.isBlank()) return false
        return PROTECTED_PATH_MARKERS.any { marker ->
            val m = marker.lowercase(Locale.ROOT)
            norm.contains(m) || norm.endsWith(m.trimEnd('/'))
        }
    }

    fun protectedZoneReason(rawPath: String): String? {
        val norm = normalizePath(rawPath)
        return when {
            norm.contains("/dcim/camera") -> "Protected Zone: Camera Photos (DCIM/Camera)"
            norm.contains("/documents") -> "Protected Zone: Personal Documents"
            norm.contains("whatsapp/databases") || norm.contains("whatsapp/backups") ->
                "Protected Zone: WhatsApp Backups & Databases"
            norm.contains("/projects/") || norm.contains("/home/projects") ->
                "Protected Zone: Termux Coding Projects"
            else -> null
        }
    }

    /**
     * Keep-at-least-1-copy safety lock for duplicate groups.
     * Given all paths in a duplicate group and the user's selected deletion set,
     * returns Pair(allowedToDelete, blockedToPreserveOneCopy).
     */
    fun enforceKeepAtLeastOneCopy(
        groupPaths: List<String>,
        selectedToDelete: Set<String>
    ): Pair<Set<String>, Set<String>> {
        val cleanGroup = groupPaths.distinct()
        if (cleanGroup.size <= 1) {
            // Never delete a sole copy via duplicate cleanup
            val blocked = selectedToDelete.filter { it in cleanGroup }.toSet()
            return emptySet<String>() to blocked
        }
        val selectedInGroup = cleanGroup.filter { it in selectedToDelete }
        if (selectedInGroup.size < cleanGroup.size) {
            return selectedInGroup.toSet() to emptySet()
        }
        // User selected EVERY copy: preserve the first non-protected (or protected if any!) copy
        val copyToKeep = cleanGroup.firstOrNull { isProtectedPath(it) } ?: cleanGroup.first()
        val allowed = selectedInGroup.filter { it != copyToKeep }.toSet()
        return allowed to setOf(copyToKeep)
    }

    /**
     * Rule 6: Evaluate critical-only proactive alerts.
     */
    fun evaluateCriticalAlert(
        tempC: Float?,
        storageFreePct: Float?,
        batteryPct: Int?,
        isCharging: Boolean
    ): CriticalAlert? {
        if (tempC != null && tempC >= CRITICAL_TEMP_C) {
            return CriticalAlert(
                type = CriticalAlertType.CRITICAL_THERMAL,
                title = "CRITICAL HEAT WARNING",
                message = "Phone temperature hit ${"%.1f".format(Locale.US, tempC)}°C. Pause heavy apps or games to cool down.",
                valueText = "${"%.1f".format(Locale.US, tempC)}°C"
            )
        }
        if (storageFreePct != null && storageFreePct < CRITICAL_STORAGE_FREE_PCT) {
            return CriticalAlert(
                type = CriticalAlertType.CRITICAL_STORAGE,
                title = "STORAGE CRITICALLY LOW",
                message = "Only ${"%.1f".format(Locale.US, storageFreePct)}% storage free. Run Deep Phone Scan to review safe cleanup options.",
                valueText = "${"%.1f".format(Locale.US, storageFreePct)}% free"
            )
        }
        if (batteryPct != null && batteryPct in 1..CRITICAL_BATTERY_PCT && !isCharging) {
            return CriticalAlert(
                type = CriticalAlertType.CRITICAL_BATTERY,
                title = "CRITICAL BATTERY",
                message = "Battery is at $batteryPct% and discharging. Connect a charger soon.",
                valueText = "$batteryPct%"
            )
        }
        return null
    }

    /**
     * Strips internal tool-response prompt instructions so HUD cards never show raw boilerplate.
     */
    fun sanitizeDisplaySummary(raw: String, fallback: String = ""): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return fallback
        for (regex in INTERNAL_PROMPT_LEAK_PATTERNS) {
            if (regex.containsMatchIn(trimmed)) {
                val cleaned = regex.replace(trimmed, "").trim()
                return cleaned.ifBlank { fallback }
            }
        }
        return trimmed
    }
}
