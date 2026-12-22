package com.venomai.free.automation

import java.util.Locale
import java.util.UUID

/**
 * Pure-JVM policy engine for Human-Like AccessibilityService & Full Live Eyes.
 * Zero Android framework imports so all guardrails, speed modes, per-app rules,
 * and voice confirmation transitions are 100% unit-testable.
 */
enum class GestureSpeedMode(
    val id: String,
    val label: String,
    val shortHint: String,
    val tapMs: Long,
    val longPressMs: Long,
    val scrollDurationMs: Long,
    val scrollDelayMs: Long,
    val maxScrollRetries: Int
) {
    SAFE_SLOW(
        id = "safe_slow",
        label = "Safe Slow",
        shortHint = "Gentle human pace, easier to interrupt",
        tapMs = 110L,
        longPressMs = 850L,
        scrollDurationMs = 540L,
        scrollDelayMs = 520L,
        maxScrollRetries = 5
    ),
    BALANCED(
        id = "balanced",
        label = "Balanced",
        shortHint = "Natural default pace for daily use",
        tapMs = 75L,
        longPressMs = 720L,
        scrollDurationMs = 340L,
        scrollDelayMs = 360L,
        maxScrollRetries = 6
    ),
    FAST(
        id = "fast",
        label = "Fast",
        shortHint = "Snappy gestures for quick navigation",
        tapMs = 45L,
        longPressMs = 600L,
        scrollDurationMs = 220L,
        scrollDelayMs = 220L,
        maxScrollRetries = 8
    );

    companion object {
        fun fromId(raw: String?): GestureSpeedMode {
            val clean = raw?.trim()?.lowercase(Locale.ROOT) ?: return BALANCED
            return values().firstOrNull { it.id == clean || it.name.lowercase(Locale.ROOT) == clean } ?: BALANCED
        }
    }
}

enum class DangerCategory(
    val id: String,
    val title: String,
    val description: String,
    val hardBlock: Boolean = false
) {
    PAYMENTS_FINANCIAL(
        id = "payments_financial",
        title = "Payments & Financial",
        description = "Ask before UPI, banking, Pay, Buy, Checkout, or Transfer actions"
    ),
    DESTRUCTIVE_ACTIONS(
        id = "destructive_actions",
        title = "Destructive Actions",
        description = "Ask before Delete, Uninstall, Clear Data, Factory Reset, or Remove Account"
    ),
    SENSITIVE_INPUT(
        id = "sensitive_input",
        title = "Sensitive Input Fields",
        description = "Strictly never read, type, or click Password, OTP, PIN, Card, or CVV fields",
        hardBlock = true
    ),
    EXTERNAL_IRREVERSIBLE(
        id = "external_irreversible",
        title = "External & Irreversible",
        description = "Ask before Send Message, Post, Share, Call, or Submit Order"
    );

    companion object {
        fun fromId(raw: String?): DangerCategory? {
            val clean = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
            return values().firstOrNull { it.id == clean || it.name.lowercase(Locale.ROOT) == clean }
        }
    }
}

enum class AppControlRule(val id: String, val label: String) {
    ALLOW("allow", "Allow"),
    ASK("ask", "Ask"),
    BLOCK("block", "Block");

    companion object {
        fun fromId(raw: String?): AppControlRule {
            val clean = raw?.trim()?.lowercase(Locale.ROOT) ?: return ALLOW
            return values().firstOrNull { it.id == clean || it.name.lowercase(Locale.ROOT) == clean } ?: ALLOW
        }
    }
}

enum class SafetyDecision {
    ALLOW,
    NEEDS_VOICE_CONFIRMATION,
    BLOCK
}

enum class VoiceConfirmationDecision {
    CONFIRM,
    CANCEL,
    NONE
}

data class SafetyVerdict(
    val decision: SafetyDecision,
    val category: DangerCategory? = null,
    val reason: String = "",
    val matchedRule: AppControlRule = AppControlRule.ALLOW,
    val voicePrompt: String = ""
)

data class SafetyEventLogEntry(
    val timestampMs: Long,
    val action: String,
    val targetLabel: String,
    val packageName: String,
    val decision: String,
    val categoryId: String?,
    val reason: String
)

data class PendingSafetyAction(
    val id: String = UUID.randomUUID().toString(),
    val action: String,
    val targetLabel: String?,
    val text: String,
    val direction: String,
    val count: Int,
    val x: Int?,
    val y: Int?,
    val packageName: String,
    val category: DangerCategory?,
    val reason: String,
    val createdAtMs: Long,
    val expiresAtMs: Long
) {
    fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs
}

data class PresetControlledApp(
    val packageName: String,
    val displayName: String,
    val groupLabel: String,
    val defaultRule: AppControlRule
)

data class HumanAccessibilityConfig(
    val speedMode: GestureSpeedMode = GestureSpeedMode.BALANCED,
    val categoryEnabled: Map<DangerCategory, Boolean> = DangerCategory.values().associateWith { true },
    val customAppRules: Map<String, AppControlRule> = emptyMap(),
    val confirmationTimeoutMs: Long = DEFAULT_CONFIRMATION_TIMEOUT_MS
) {
    fun isCategoryEnabled(category: DangerCategory): Boolean = categoryEnabled[category] ?: true

    companion object {
        const val DEFAULT_CONFIRMATION_TIMEOUT_MS = 15_000L
        const val MAX_SAFETY_LOG_ENTRIES = 50
    }
}

object AccessibilityControlPolicy {

    val PRESET_CONTROLLED_APPS: List<PresetControlledApp> = listOf(
        PresetControlledApp("com.google.android.apps.nbu.paisa.user", "Google Pay", "UPI / Payments", AppControlRule.BLOCK),
        PresetControlledApp("com.phonepe.app", "PhonePe", "UPI / Payments", AppControlRule.BLOCK),
        PresetControlledApp("net.one97.paytm", "Paytm", "UPI / Payments", AppControlRule.BLOCK),
        PresetControlledApp("in.org.npci.upiapp", "BHIM UPI", "UPI / Payments", AppControlRule.BLOCK),
        PresetControlledApp("com.sbi.lotusintouch", "YONO SBI", "Banking", AppControlRule.BLOCK),
        PresetControlledApp("com.snapwork.hdfc", "HDFC Bank", "Banking", AppControlRule.BLOCK),
        PresetControlledApp("com.csam.icici.bank.imobile", "iMobile Pay", "Banking", AppControlRule.BLOCK),
        PresetControlledApp("com.x8bit.bitwarden", "Bitwarden", "Password Manager", AppControlRule.BLOCK),
        PresetControlledApp("com.onepassword.android", "1Password", "Password Manager", AppControlRule.BLOCK),
        PresetControlledApp("com.android.settings", "System Settings", "System", AppControlRule.ASK),
        PresetControlledApp("com.android.vending", "Google Play Store", "Purchases", AppControlRule.ASK)
    )

    private val PRESET_RULE_MAP: Map<String, AppControlRule> =
        PRESET_CONTROLLED_APPS.associate { it.packageName.lowercase(Locale.ROOT) to it.defaultRule }

    private val SENSITIVE_INPUT_TOKENS = listOf(
        "password", "passcode", "passwd", "pwd",
        "otp", "one time password", "one-time password", "verification code", "2fa", "totp",
        "upi pin", "atm pin", "mpin", "pin code", "enter pin", "security pin",
        "cvv", "cvc", "card number", "credit card", "debit card", "expiry", "expiration date",
        "account number", "routing number", "ifsc", "aadhaar", "pan card", "ssn"
    )

    private val PAYMENT_TOKENS = listOf(
        "pay now", "pay ", "proceed to pay", "send money", "transfer", "upi",
        "buy now", "buy ", "checkout", "place order", "confirm payment", "complete payment",
        "make payment", "bank transfer", "recharge", "add money", "withdraw", "bhugtan", "paise bhejo"
    )

    private val DESTRUCTIVE_TOKENS = listOf(
        "delete", "uninstall", "clear data", "clear storage", "factory reset", "reset phone",
        "erase all", "remove account", "delete account", "format", "wipe", "permanently remove",
        "revoke", "disable account", "hatao", "mita do", "delete karo"
    )

    private val EXTERNAL_IRREVERSIBLE_TOKENS = listOf(
        "send message", "send sms", "send email", "send", "post", "publish",
        "share", "call", "dial", "submit order", "submit", "confirm order",
        "book now", "reply", "tweet", "upload", "bhejo", "post karo", "call lagao"
    )

    private val CANCEL_PHRASES = listOf(
        "cancel", "ruko", "ruk jao", "stop", "nahi", "nahin", "no", "nope",
        "mat karo", "rehne do", "abort", "dont", "don't", "do not", "chhodo", "band karo"
    )

    private val CONFIRM_PHRASES = listOf(
        "confirm", "haan", "han", "haanji", "yes", "yeah", "yep", "kar do", "kardo",
        "proceed", "go ahead", "approve", "ok", "okay", "theek hai", "thik hai", "chalo"
    )

    private val NAVIGATION_ONLY_ACTIONS = setOf("back", "home", "recents", "overview")

    fun resolveAppRule(packageName: String?, config: HumanAccessibilityConfig): AppControlRule {
        val pkg = packageName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (pkg.isBlank()) return AppControlRule.ALLOW
        config.customAppRules.entries.firstOrNull {
            it.key.trim().lowercase(Locale.ROOT) == pkg
        }?.let { return it.value }
        return PRESET_RULE_MAP[pkg] ?: AppControlRule.ALLOW
    }

    fun isSensitiveInputField(
        label: String?,
        className: String? = null,
        isPassword: Boolean = false
    ): Boolean {
        if (isPassword) return true
        val combined = listOfNotNull(label, className)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
            .trim()
        if (combined.isBlank()) return false
        return SENSITIVE_INPUT_TOKENS.any { token -> matchesToken(combined, token) }
    }

    fun classifyDangerCategory(
        action: String,
        targetLabel: String?,
        text: String? = null,
        packageName: String? = null,
        isPassword: Boolean = false
    ): DangerCategory? {
        val normalizedAction = action.trim().lowercase(Locale.ROOT)
        if (normalizedAction in NAVIGATION_ONLY_ACTIONS) return null

        if (isSensitiveInputField(label = targetLabel, className = null, isPassword = isPassword)) {
            return DangerCategory.SENSITIVE_INPUT
        }

        val targetLower = targetLabel?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val combinedTarget = if (normalizedAction in setOf("type", "input", "set_text")) {
            listOf(targetLower, text?.trim()?.lowercase(Locale.ROOT).orEmpty()).joinToString(" ").trim()
        } else {
            targetLower
        }

        // Scroll gestures without a tap target are navigation, not irreversible button taps.
        if (normalizedAction == "scroll" || normalizedAction == "swipe") return null

        if (PAYMENT_TOKENS.any { matchesToken(combinedTarget, it) }) {
            return DangerCategory.PAYMENTS_FINANCIAL
        }
        if (DESTRUCTIVE_TOKENS.any { matchesToken(combinedTarget, it) }) {
            return DangerCategory.DESTRUCTIVE_ACTIONS
        }
        if (EXTERNAL_IRREVERSIBLE_TOKENS.any { matchesToken(combinedTarget, it) }) {
            return DangerCategory.EXTERNAL_IRREVERSIBLE
        }

        // Extra package hint for financial apps if user overrides app rule to ALLOW
        val pkgLower = packageName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (pkgLower.isNotBlank() && isFinancialPackageName(pkgLower) && normalizedAction in setOf("tap", "click", "long_press", "long_click", "scroll_and_tap", "find_and_tap")) {
            if (targetLower.contains("ok") || targetLower.contains("continue") || targetLower.contains("next")) {
                return DangerCategory.PAYMENTS_FINANCIAL
            }
        }

        return null
    }

    fun evaluateActionSafety(
        config: HumanAccessibilityConfig,
        action: String,
        targetLabel: String?,
        text: String? = null,
        packageName: String? = null,
        isPassword: Boolean = false
    ): SafetyVerdict {
        val normalizedAction = action.trim().lowercase(Locale.ROOT)
        if (normalizedAction in NAVIGATION_ONLY_ACTIONS) {
            return SafetyVerdict(SafetyDecision.ALLOW, reason = "Safe system navigation")
        }

        val appRule = resolveAppRule(packageName, config)

        // 1. Sensitive input fields are strictly hard-blocked whenever the guardrail is ON.
        if (config.isCategoryEnabled(DangerCategory.SENSITIVE_INPUT) &&
            isSensitiveInputField(label = targetLabel, isPassword = isPassword)
        ) {
            return SafetyVerdict(
                decision = SafetyDecision.BLOCK,
                category = DangerCategory.SENSITIVE_INPUT,
                matchedRule = appRule,
                reason = "Blocked sensitive input field (${targetLabel?.ifBlank { "Password/OTP/PIN" } ?: "Password/OTP/PIN"}). Venom never reads, types, or clicks sensitive credentials."
            )
        }

        // 2. Per-app BLOCK rule stops all screen interaction inside that app.
        if (appRule == AppControlRule.BLOCK) {
            return SafetyVerdict(
                decision = SafetyDecision.BLOCK,
                category = null,
                matchedRule = AppControlRule.BLOCK,
                reason = "Screen control is blocked for ${packageName?.ifBlank { "this app" } ?: "this app"} by your Per-App Control rule."
            )
        }

        // 3. Enabled danger categories require voice confirmation.
        val danger = classifyDangerCategory(action, targetLabel, text, packageName, isPassword)
        if (danger != null && config.isCategoryEnabled(danger)) {
            if (danger.hardBlock) {
                return SafetyVerdict(
                    decision = SafetyDecision.BLOCK,
                    category = danger,
                    matchedRule = appRule,
                    reason = "Blocked by ${danger.title} guardrail."
                )
            }
            val safeTarget = targetLabel?.trim()?.ifBlank { action } ?: action
            return SafetyVerdict(
                decision = SafetyDecision.NEEDS_VOICE_CONFIRMATION,
                category = danger,
                matchedRule = appRule,
                reason = "${danger.title} guardrail triggered for '$safeTarget'.",
                voicePrompt = "Confirm karu? Ye ${danger.title} action hai ('$safeTarget')."
            )
        }

        // 4. Per-app ASK rule requires voice confirmation even for non-keyword actions.
        if (appRule == AppControlRule.ASK && normalizedAction !in setOf("scroll", "swipe")) {
            val safeTarget = targetLabel?.trim()?.ifBlank { action } ?: action
            return SafetyVerdict(
                decision = SafetyDecision.NEEDS_VOICE_CONFIRMATION,
                category = null,
                matchedRule = AppControlRule.ASK,
                reason = "Per-App rule asks before acting in ${packageName?.ifBlank { "this app" } ?: "this app"}.",
                voicePrompt = "Confirm karu? Is app mein '$safeTarget' karna hai."
            )
        }

        return SafetyVerdict(SafetyDecision.ALLOW, matchedRule = appRule, reason = "Allowed")
    }

    fun classifyVoiceConfirmation(transcript: String?): VoiceConfirmationDecision {
        val clean = transcript?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (clean.isBlank()) return VoiceConfirmationDecision.NONE

        // Cancel always wins over confirm for safety if both appear in one utterance.
        if (CANCEL_PHRASES.any { matchesToken(clean, it) }) {
            return VoiceConfirmationDecision.CANCEL
        }
        if (CONFIRM_PHRASES.any { matchesToken(clean, it) }) {
            return VoiceConfirmationDecision.CONFIRM
        }
        return VoiceConfirmationDecision.NONE
    }

    fun appendSafetyLog(
        existing: List<SafetyEventLogEntry>,
        entry: SafetyEventLogEntry,
        maxEntries: Int = HumanAccessibilityConfig.MAX_SAFETY_LOG_ENTRIES
    ): List<SafetyEventLogEntry> {
        val safeMax = maxEntries.coerceAtLeast(1)
        return (listOf(entry) + existing).take(safeMax)
    }

    private fun isFinancialPackageName(pkgLower: String): Boolean {
        return pkgLower.contains("bank") ||
            pkgLower.contains("upi") ||
            pkgLower.contains("paytm") ||
            pkgLower.contains("phonepe") ||
            pkgLower.contains("paisa") ||
            pkgLower.contains("hdfc") ||
            pkgLower.contains("icici") ||
            pkgLower.contains("sbi")
    }

    private fun matchesToken(haystack: String, token: String): Boolean {
        val t = token.trim().lowercase(Locale.ROOT)
        if (t.isBlank()) return false
        if (t.contains(" ")) return haystack.contains(t)
        val regex = Regex("(^|[^a-z0-9])${Regex.escape(t)}([^a-z0-9]|$)")
        return regex.containsMatchIn(haystack)
    }
}
