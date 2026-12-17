package com.venomai.free.data.remote

import com.venomai.free.data.model.PlanTier

data class DailyStreakRewardDecision(
    val streakDays: Int,
    val bonusMinutesToday: Int,
    val bonusSecondsToday: Int,
    val bannerText: String
)

data class SupportTicketValidationResult(
    val isValid: Boolean,
    val errorMessage: String = "",
    val sanitizedCategory: String = "General",
    val sanitizedSubject: String = "",
    val sanitizedMessage: String = ""
)

/**
 * Pure, unit-tested Phase C evaluator for Daily Streak Bonus Free Minutes,
 * Smart Review Prompt, Sponsor Card targeting, Festival Theme windowing,
 * and In-App Support Ticket validation.
 */
object AdminPhaseCPolicyEvaluator {

    private const val MILLIS_PER_DAY: Long = 86_400_000L

    fun evaluateDailyStreakReward(
        config: RemoteDailyStreakConfig,
        currentStreakDays: Int,
        effectiveTier: PlanTier
    ): DailyStreakRewardDecision {
        val safeDays = currentStreakDays.coerceAtLeast(1)
        if (!config.enabled || effectiveTier != PlanTier.FREE || config.bonusMinutesPerDay <= 0) {
            return DailyStreakRewardDecision(
                streakDays = safeDays,
                bonusMinutesToday = 0,
                bonusSecondsToday = 0,
                bannerText = ""
            )
        }
        val cappedDays = safeDays.coerceAtMost(config.maxStreakDays.coerceAtLeast(1))
        val rawMinutes = cappedDays * config.bonusMinutesPerDay
        val bonusMinutes = rawMinutes.coerceIn(0, config.maxDailyBonusMinutes.coerceAtLeast(0))
        val banner = if (bonusMinutes > 0) {
            config.milestoneMessage
                .trim()
                .ifBlank { "Day {streak_days} streak active: +{bonus_minutes} min bonus Free voice today." }
                .replace("{streak_days}", safeDays.toString(), ignoreCase = true)
                .replace("{bonus_minutes}", bonusMinutes.toString(), ignoreCase = true)
        } else {
            ""
        }
        return DailyStreakRewardDecision(
            streakDays = safeDays,
            bonusMinutesToday = bonusMinutes,
            bonusSecondsToday = bonusMinutes * 60,
            bannerText = banner
        )
    }

    fun shouldShowSmartReviewPrompt(
        config: RemoteReviewPromptConfig,
        completedSessions: Int,
        lastPromptedAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (!config.enabled) return false
        if (!isSafeHttpUrl(config.reviewUrl.trim())) return false
        val minSessions = config.minSessionsBeforePrompt.coerceAtLeast(1)
        if (completedSessions < minSessions) return false
        if (lastPromptedAtMs <= 0L) return true
        val cooldownMs = config.cooldownDays.coerceAtLeast(1).toLong() * MILLIS_PER_DAY
        return (nowMs - lastPromptedAtMs) >= cooldownMs
    }

    fun isSponsorCardEligible(
        config: RemoteSponsorCardConfig,
        effectiveTier: PlanTier
    ): Boolean {
        if (!config.enabled) return false
        if (config.title.isBlank()) return false
        if (!isSafeHttpUrl(config.targetUrl.trim())) return false
        return when (config.audience.trim().lowercase()) {
            "", "all" -> true
            "free" -> effectiveTier == PlanTier.FREE
            "paid" -> effectiveTier == PlanTier.PRO || effectiveTier == PlanTier.MAX
            "pro" -> effectiveTier == PlanTier.PRO
            "max" -> effectiveTier == PlanTier.MAX
            else -> false
        }
    }

    fun isFestivalThemeActive(
        config: RemoteFestivalThemeConfig,
        nowMs: Long
    ): Boolean {
        if (!config.enabled) return false
        if (config.badgeText.isBlank() && config.headline.isBlank()) return false
        if (config.startAtMs > 0L && nowMs < config.startAtMs) return false
        if (config.endAtMs > 0L && nowMs > config.endAtMs) return false
        return true
    }

    fun validateSupportTicket(
        category: String,
        subject: String,
        message: String
    ): SupportTicketValidationResult {
        val cleanCategory = category.trim().ifBlank { "General" }.take(32)
        val cleanSubject = subject.trim().take(120)
        val cleanMessage = message.trim().take(1500)

        if (cleanSubject.length < 3) {
            return SupportTicketValidationResult(
                isValid = false,
                errorMessage = "Please enter a short subject (at least 3 characters)."
            )
        }
        if (cleanMessage.length < 10) {
            return SupportTicketValidationResult(
                isValid = false,
                errorMessage = "Please describe your issue in at least 10 characters."
            )
        }
        return SupportTicketValidationResult(
            isValid = true,
            sanitizedCategory = cleanCategory,
            sanitizedSubject = cleanSubject,
            sanitizedMessage = cleanMessage
        )
    }

    fun generateTicketId(nowMs: Long = System.currentTimeMillis()): String {
        val suffix = ((nowMs % 9000L) + 1000L).toString()
        return "TKT-${nowMs / 1000L}-$suffix"
    }

    private fun isSafeHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }
}
