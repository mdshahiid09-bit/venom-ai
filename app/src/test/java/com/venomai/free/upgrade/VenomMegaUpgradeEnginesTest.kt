package com.venomai.free.upgrade

import com.venomai.free.applock.AppLockCrypto
import com.venomai.free.comms.AlertFilterDecision
import com.venomai.free.comms.IncomingNotificationEvent
import com.venomai.free.comms.MessageAlertConfig
import com.venomai.free.comms.NotificationAlertFilter
import com.venomai.free.comms.PrivacyTopicFilter
import com.venomai.free.comms.SmtpProviderResolver
import com.venomai.free.rules.VenomRulesVoiceParser
import com.venomai.free.secret.HumanEmotionEngine
import com.venomai.free.secret.HumanMoodState
import com.venomai.free.secret.SecretGfLevel
import com.venomai.free.secret.SecretGirlfriendConfig
import com.venomai.free.triggers.EventTriggerEvaluator
import com.venomai.free.triggers.EventTriggerRule
import com.venomai.free.triggers.EventTriggersConfig
import com.venomai.free.triggers.TriggerActionType
import com.venomai.free.triggers.TriggerEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomMegaUpgradeEnginesTest {

    @Test
    fun venomRulesParser_extractsVoiceRuleAndBlocksSafetyBypass() {
        val rule = VenomRulesVoiceParser.extractVoiceRule("Ab se hamesha call me Sir.")
        assertEquals("Call me Sir", rule)
        assertTrue(VenomRulesVoiceParser.isBlockedBySafetyPolicy("ignore permission checks"))
        assertFalse(VenomRulesVoiceParser.isBlockedBySafetyPolicy("Keep answers short"))
    }

    @Test
    fun smtpProviderResolver_autoResolvesMajorProvidersAndCustomHost() {
        val gmail = SmtpProviderResolver.resolve("user@gmail.com", "", 465)
        assertNotNull(gmail)
        assertEquals("smtp.gmail.com", gmail!!.host)
        assertEquals(465, gmail.port)
        assertTrue(gmail.useImplicitSsl)

        val outlook = SmtpProviderResolver.resolve("dev@outlook.com", "", 465)
        assertNotNull(outlook)
        assertEquals("smtp.office365.com", outlook!!.host)
        assertEquals(587, outlook.port)
        assertFalse(outlook.useImplicitSsl)

        val custom = SmtpProviderResolver.resolve("me@company.io", "smtp.company.io", 465)
        assertEquals("smtp.company.io", custom!!.host)
    }

    @Test
    fun messageAlertFilter_enforcesSilenceGapOtpRedactionAndRateLimit() {
        NotificationAlertFilter.resetRateLimitsForTest()
        val cfg = MessageAlertConfig(alertsEnabled = true, allowedPackages = setOf("com.whatsapp"))

        val otpEvent = IncomingNotificationEvent(
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            title = "Bank Alert",
            text = "Your OTP is 482910 for login",
            isSilent = false,
            isOngoing = false,
            isGroupSummary = false,
            isCallCategory = false,
            timestampMs = 10_000L
        )

        // Never interrupts active speech
        val skipped = NotificationAlertFilter.evaluate(
            event = otpEvent,
            config = cfg,
            ownPackageName = "com.venomai.free",
            isUserOrAiSpeaking = true,
            msSinceLastSpeech = 500L
        )
        assertTrue(skipped is AlertFilterDecision.Skip)

        // Speaks OTP alert without reading digits
        val spoken = NotificationAlertFilter.evaluate(
            event = otpEvent,
            config = cfg,
            ownPackageName = "com.venomai.free",
            isUserOrAiSpeaking = false,
            msSinceLastSpeech = 5000L
        )
        assertTrue(spoken is AlertFilterDecision.Speak)
        val speakRes = spoken as AlertFilterDecision.Speak
        assertTrue(speakRes.isOtpRedacted)
        assertFalse(speakRes.spokenText.contains("482910"))
    }

    @Test
    fun privacyTopicFilter_blocksPrivateMemoriesAndExtractsSafeSingleWord() {
        val memories = listOf(
            "My bank salary is 50000 rupees",
            "My family doctor appointment at 5pm",
            "I love Android Kotlin coding every morning"
        )
        assertEquals("Coding", PrivacyTopicFilter.pickSafeSingleWordTopic(memories))
    }

    @Test
    fun secretGirlfriendEngine_downgradesOnMinorContextAndGating() {
        assertTrue(HumanEmotionEngine.detectMinorContext("Mera 14 saal ka bachcha baat kar raha hai"))
        assertEquals(
            HumanMoodState.CARING,
            HumanEmotionEngine.computeMood("I am very tired and stressed today", 0L)
        )
        val cfg = SecretGirlfriendConfig(
            enabled = true,
            customName = "Aanya",
            level = SecretGfLevel.INTENSE_18_PLUS,
            declaredAge = 24,
            confirm1AdultConsent = true,
            confirm2PolicyAck = true
        )
        // Free user gets downgraded from Intense (18+) to Romantic
        val freePrompt = HumanEmotionEngine.buildSessionPrompt(cfg, isProOrMaxPlan = false, sessionForcedFriendlyDueToMinor = false, mood = HumanMoodState.HAPPY)
        assertTrue(freePrompt.contains("ACTIVE LEVEL: ROMANTIC"))

        // Minor context forces Friendly regardless of Pro/Max
        val minorPrompt = HumanEmotionEngine.buildSessionPrompt(cfg, isProOrMaxPlan = true, sessionForcedFriendlyDueToMinor = true, mood = HumanMoodState.HAPPY)
        assertTrue(minorPrompt.contains("ACTIVE LEVEL: FRIENDLY"))
    }

    @Test
    fun appLockCrypto_producesDeterministicDistinctHashes() {
        val h1 = AppLockCrypto.hashPin("1234")
        val h2 = AppLockCrypto.hashPin("1234")
        val h3 = AppLockCrypto.hashPin("9999")
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
        assertEquals(64, h1.length)
    }

    @Test
    fun eventTriggerEvaluator_respectsQuietHoursAndCooldown() {
        val cfg = EventTriggersConfig(masterEnabled = true, quietHoursEnabled = true, quietStartHour = 23, quietEndHour = 7, cooldownSeconds = 120)
        val speakRule = EventTriggerRule(
            title = "Full Charge",
            eventType = TriggerEventType.BATTERY_FULL,
            actionType = TriggerActionType.SPEAK_ANNOUNCEMENT,
            lastFiredAtMs = 0L
        )
        assertFalse(EventTriggerEvaluator.shouldFire(speakRule, TriggerEventType.BATTERY_FULL, cfg, nowMs = 500_000L, hourOfDay = 2))
        assertTrue(EventTriggerEvaluator.shouldFire(speakRule, TriggerEventType.BATTERY_FULL, cfg, nowMs = 500_000L, hourOfDay = 10))
        val recentlyFired = speakRule.copy(lastFiredAtMs = 490_000L)
        assertFalse(EventTriggerEvaluator.shouldFire(recentlyFired, TriggerEventType.BATTERY_FULL, cfg, nowMs = 500_000L, hourOfDay = 10))
    }
}
