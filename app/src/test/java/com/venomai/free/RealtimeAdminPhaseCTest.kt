package com.venomai.free

import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.remote.AdminPhaseCPolicyEvaluator
import com.venomai.free.data.remote.RemoteDailyStreakConfig
import com.venomai.free.data.remote.RemoteFestivalThemeConfig
import com.venomai.free.data.remote.RemoteReviewPromptConfig
import com.venomai.free.data.remote.RemoteSponsorCardConfig
import com.venomai.free.data.remote.RtdbPayloadMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeAdminPhaseCTest {

    @Test
    fun parsePublicRootMap_parsesAllPhaseCNodesCleanly() {
        val raw = mapOf(
            "onboarding_faq" to mapOf(
                "welcomeHeadline" to "Welcome to Venom AI",
                "welcomeSubheadline" to "Your real-time voice assistant",
                "consentDisclosureText" to "Audio is streamed live to Gemini.",
                "privacyPolicyUrl" to "https://venom-ai-pro.web.app/privacy",
                "faqItems" to listOf(
                    mapOf(
                        "id" to "faq_1",
                        "question" to "How to activate license?",
                        "answer" to "Open Plans & License and paste your key.",
                        "category" to "License"
                    )
                ),
                "updatedAtMs" to 1765930000000L
            ),
            "daily_streak" to mapOf(
                "enabled" to true,
                "bonusMinutesPerDay" to 5,
                "maxStreakDays" to 7,
                "maxDailyBonusMinutes" to 30,
                "milestoneMessage" to "Day {streak_days} streak: +{bonus_minutes} min bonus!",
                "updatedAtMs" to 1765930000001L
            ),
            "review_prompt" to mapOf(
                "enabled" to true,
                "minSessionsBeforePrompt" to 3,
                "cooldownDays" to 14,
                "title" to "Love Venom AI?",
                "message" to "Leave a quick rating.",
                "reviewUrl" to "https://venom-ai-pro.web.app/review",
                "updatedAtMs" to 1765930000002L
            ),
            "sponsor_card" to mapOf(
                "enabled" to true,
                "badgeLabel" to "Featured",
                "title" to "Venom Pro Annual",
                "subtitle" to "Save 40 percent today",
                "ctaLabel" to "Check Offer",
                "targetUrl" to "https://t.me/venom_zbot",
                "audience" to "free",
                "updatedAtMs" to 1765930000003L
            ),
            "festival_theme" to mapOf(
                "enabled" to true,
                "badgeText" to "Eid Mubarak Edition",
                "headline" to "Warm festive wishes",
                "accentColorHex" to "#F59E0B",
                "startAtMs" to 1000L,
                "endAtMs" to 9000L,
                "updatedAtMs" to 1765930000004L
            )
        )

        val snap = RtdbPayloadMapper.parsePublicRootMap(raw, syncedAtMs = 5000L)

        assertEquals("Welcome to Venom AI", snap.onboardingFaq.welcomeHeadline)
        assertEquals(1, snap.onboardingFaq.faqItems.size)
        assertEquals("How to activate license?", snap.onboardingFaq.faqItems.first().question)

        assertTrue(snap.dailyStreak.enabled)
        assertEquals(5, snap.dailyStreak.bonusMinutesPerDay)
        assertEquals(30, snap.dailyStreak.maxDailyBonusMinutes)

        assertTrue(snap.reviewPrompt.enabled)
        assertEquals(3, snap.reviewPrompt.minSessionsBeforePrompt)
        assertEquals(14, snap.reviewPrompt.cooldownDays)

        assertTrue(snap.sponsorCard.enabled)
        assertEquals("free", snap.sponsorCard.audience)
        assertEquals("https://t.me/venom_zbot", snap.sponsorCard.targetUrl)

        assertTrue(snap.festivalTheme.enabled)
        assertEquals("Eid Mubarak Edition", snap.festivalTheme.badgeText)
        assertEquals("#F59E0B", snap.festivalTheme.accentColorHex)
    }

    @Test
    fun evaluateDailyStreakReward_appliesCapAndTierFilter() {
        val cfg = RemoteDailyStreakConfig(
            enabled = true,
            bonusMinutesPerDay = 5,
            maxStreakDays = 10,
            maxDailyBonusMinutes = 20,
            milestoneMessage = "Day {streak_days}: +{bonus_minutes}m"
        )
        val freeDay3 = AdminPhaseCPolicyEvaluator.evaluateDailyStreakReward(cfg, 3, PlanTier.FREE)
        assertEquals(15, freeDay3.bonusMinutesToday)
        assertEquals(900, freeDay3.bonusSecondsToday)
        assertEquals("Day 3: +15m", freeDay3.bannerText)

        val freeDay6Capped = AdminPhaseCPolicyEvaluator.evaluateDailyStreakReward(cfg, 6, PlanTier.FREE)
        assertEquals(20, freeDay6Capped.bonusMinutesToday)

        val proDay5 = AdminPhaseCPolicyEvaluator.evaluateDailyStreakReward(cfg, 5, PlanTier.PRO)
        assertEquals(0, proDay5.bonusMinutesToday)
    }

    @Test
    fun shouldShowSmartReviewPrompt_checksThresholdCooldownAndUrl() {
        val cfg = RemoteReviewPromptConfig(
            enabled = true,
            minSessionsBeforePrompt = 3,
            cooldownDays = 7,
            reviewUrl = "https://venom-ai-pro.web.app/review"
        )
        assertFalse(AdminPhaseCPolicyEvaluator.shouldShowSmartReviewPrompt(cfg, 2, 0L, 100_000L))
        assertTrue(AdminPhaseCPolicyEvaluator.shouldShowSmartReviewPrompt(cfg, 3, 0L, 100_000L))

        val dayMs = 86_400_000L
        assertFalse(AdminPhaseCPolicyEvaluator.shouldShowSmartReviewPrompt(cfg, 5, 10 * dayMs, 15 * dayMs))
        assertTrue(AdminPhaseCPolicyEvaluator.shouldShowSmartReviewPrompt(cfg, 5, 10 * dayMs, 18 * dayMs))

        val badUrlCfg = cfg.copy(reviewUrl = "javascript:void(0)")
        assertFalse(AdminPhaseCPolicyEvaluator.shouldShowSmartReviewPrompt(badUrlCfg, 5, 0L, 100_000L))
    }

    @Test
    fun isSponsorCardEligible_matchesAudienceAndSafety() {
        val sponsor = RemoteSponsorCardConfig(
            enabled = true,
            title = "Upgrade Now",
            targetUrl = "https://t.me/venom_zbot",
            audience = "free"
        )
        assertTrue(AdminPhaseCPolicyEvaluator.isSponsorCardEligible(sponsor, PlanTier.FREE))
        assertFalse(AdminPhaseCPolicyEvaluator.isSponsorCardEligible(sponsor, PlanTier.PRO))
        assertTrue(AdminPhaseCPolicyEvaluator.isSponsorCardEligible(sponsor.copy(audience = "paid"), PlanTier.MAX))
        assertFalse(AdminPhaseCPolicyEvaluator.isSponsorCardEligible(sponsor.copy(enabled = false), PlanTier.FREE))
    }

    @Test
    fun isFestivalThemeActive_enforcesScheduleWindow() {
        val fest = RemoteFestivalThemeConfig(
            enabled = true,
            badgeText = "Diwali Special",
            startAtMs = 1000L,
            endAtMs = 5000L
        )
        assertFalse(AdminPhaseCPolicyEvaluator.isFestivalThemeActive(fest, 500L))
        assertTrue(AdminPhaseCPolicyEvaluator.isFestivalThemeActive(fest, 3000L))
        assertFalse(AdminPhaseCPolicyEvaluator.isFestivalThemeActive(fest, 6000L))
    }

    @Test
    fun validateSupportTicket_validatesAndGeneratesId() {
        assertFalse(AdminPhaseCPolicyEvaluator.validateSupportTicket("Bug", "Hi", "Too short").isValid)
        val ok = AdminPhaseCPolicyEvaluator.validateSupportTicket("Billing", "PRO Key Issue", "My license key is showing pending after payment.")
        assertTrue(ok.isValid)
        assertEquals("Billing", ok.sanitizedCategory)
        val ticketId = AdminPhaseCPolicyEvaluator.generateTicketId(1765930000000L)
        assertTrue(ticketId.startsWith("TKT-"))
    }
}
