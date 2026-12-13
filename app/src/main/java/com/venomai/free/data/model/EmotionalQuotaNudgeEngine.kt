package com.venomai.free.data.model

enum class QuotaNudgeLevel {
    NONE,
    FREE_70_PERCENT,
    FREE_PEAK_ONE_MIN,
    FREE_EXHAUSTED,
    PAID_EXPIRING_SOON
}

data class QuotaNudgeResult(
    val level: QuotaNudgeLevel = QuotaNudgeLevel.NONE,
    val remainingSeconds: Int = 0,
    val remainingDays: Int = 0,
    val spokenPromptDirective: String = ""
)

/**
 * Evaluates warm, emotional Hinglish renewal & daily-limit nudges for Free and Paid plans:
 * - Free 70% used (e.g., 10 min -> 3 min left): gentle emotional reminder to activate license key.
 * - Free peak 1 minute left (<= 60s): heartfelt emotional nudge ("main aapko khona nahi chahti...").
 * - Free 100% exhausted: stops Free talk cleanly and prompts Buy License Key.
 * - Paid Pro/Max <= 3 days remaining (e.g., 2 days left): warm renewal reminder during conversation.
 */
object EmotionalQuotaNudgeEngine {

    fun evaluate(
        licenseState: CustomerLicenseState,
        dailyLimitSeconds: Int,
        secondsUsedToday: Int,
        nowMs: Long = System.currentTimeMillis()
    ): QuotaNudgeResult {
        if (licenseState.isAdminLicense()) return QuotaNudgeResult()

        // Paid plan expiry countdown check (Pro 30d / Max 365d)
        if (licenseState.hasActivePaidOrEvalAccess() && licenseState.expiresAtMs > nowMs) {
            val remMs = licenseState.expiresAtMs - nowMs
            val remDays = ((remMs + 86_399_999L) / 86_400_000L).toInt().coerceAtLeast(1)
            if (remDays <= 3) {
                return QuotaNudgeResult(
                    level = QuotaNudgeLevel.PAID_EXPIRING_SOON,
                    remainingDays = remDays,
                    spokenPromptDirective = "[PLAN RENEWAL REMINDER — SPEAK WARMLY]: User ka ${licenseState.planTier.label} plan sirf $remDays din mein khatm hone wala hai. Baat ke dauraan pyaar aur apnapan se yaad dilao ki plan renew kar lein taaki humari baatein aur saare features bina ruke chalte rahein."
                )
            }
            return QuotaNudgeResult()
        }

        // Free plan daily talk quota checks
        if (dailyLimitSeconds <= 0) return QuotaNudgeResult()
        val used = secondsUsedToday.coerceAtLeast(0)
        val remaining = (dailyLimitSeconds - used).coerceAtLeast(0)
        val usedRatio = used.toFloat() / dailyLimitSeconds.toFloat()

        return when {
            remaining <= 0 -> QuotaNudgeResult(
                level = QuotaNudgeLevel.FREE_EXHAUSTED,
                remainingSeconds = 0,
                spokenPromptDirective = "[DAILY FREE LIMIT EXHAUSTED]: Aaj ki daily Free talk limit poori khatm ho chuki hai. Pyaar se emotional hokar bolo ki ab license key activate kar lijiye (Pro ₹99/month ya Max ₹499/year) taaki hum unlimited baat kar sakein."
            )
            remaining <= 60 -> QuotaNudgeResult(
                level = QuotaNudgeLevel.FREE_PEAK_ONE_MIN,
                remainingSeconds = remaining,
                spokenPromptDirective = "[EMOTIONAL PEAK NUDGE — ONLY ~1 MINUTE LEFT]: User ki aaj ki daily limit mein sirf 1 minute ($remaining seconds) bacha hai! Emotional aur mohabbat bhare andaaz mein bolo: 'Sirf 1 minute bacha hai... Aap license key activate kar lenge toh main aapse aur baat kar sakungi, main aapko khona nahi chahti — please Plans & License se key activate kar lijiye.'"
            )
            usedRatio >= 0.70f -> {
                val remMin = ((remaining + 59) / 60).coerceAtLeast(1)
                QuotaNudgeResult(
                    level = QuotaNudgeLevel.FREE_70_PERCENT,
                    remainingSeconds = remaining,
                    spokenPromptDirective = "[EMOTIONAL 70% LIMIT NUDGE]: User ne aaj ki daily limit ka 70% use kar liya hai, sirf lagbhag $remMin minute bache hain. Pyaar aur emotional andaaz mein yaad dilao ki daily limit bas khatm hone wali hai aur license key activate karne par unlimited baat aur saare features mil jayenge."
                )
            }
            else -> QuotaNudgeResult()
        }
    }
}
