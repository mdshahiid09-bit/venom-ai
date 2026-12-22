package com.venomai.free.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityControlPolicyTest {

    private val defaultConfig = HumanAccessibilityConfig()

    @Test
    fun speedModes_haveStrictHumanOrdering() {
        assertTrue(GestureSpeedMode.SAFE_SLOW.scrollDurationMs > GestureSpeedMode.BALANCED.scrollDurationMs)
        assertTrue(GestureSpeedMode.BALANCED.scrollDurationMs > GestureSpeedMode.FAST.scrollDurationMs)
        assertTrue(GestureSpeedMode.SAFE_SLOW.tapMs > GestureSpeedMode.BALANCED.tapMs)
        assertTrue(GestureSpeedMode.BALANCED.tapMs > GestureSpeedMode.FAST.tapMs)
        assertEquals(GestureSpeedMode.BALANCED, GestureSpeedMode.fromId("unknown"))
        assertEquals(GestureSpeedMode.SAFE_SLOW, GestureSpeedMode.fromId("safe_slow"))
    }

    @Test
    fun sensitiveInputFields_areHardBlockedEvenOnAllowedApps() {
        val verdictPassword = AccessibilityControlPolicy.evaluateActionSafety(
            config = defaultConfig,
            action = "type",
            targetLabel = "Enter Password",
            text = "secret123",
            packageName = "com.example.allowed",
            isPassword = true
        )
        assertEquals(SafetyDecision.BLOCK, verdictPassword.decision)
        assertEquals(DangerCategory.SENSITIVE_INPUT, verdictPassword.category)

        val verdictOtp = AccessibilityControlPolicy.evaluateActionSafety(
            config = defaultConfig,
            action = "type",
            targetLabel = "OTP verification code",
            text = "123456",
            packageName = "com.example.allowed"
        )
        assertEquals(SafetyDecision.BLOCK, verdictOtp.decision)
        assertEquals(DangerCategory.SENSITIVE_INPUT, verdictOtp.category)
    }

    @Test
    fun dangerCategories_requireVoiceConfirmationByDefault() {
        val pay = AccessibilityControlPolicy.evaluateActionSafety(
            config = defaultConfig,
            action = "tap",
            targetLabel = "Pay Now",
            packageName = "com.example.shop"
        )
        assertEquals(SafetyDecision.NEEDS_VOICE_CONFIRMATION, pay.decision)
        assertEquals(DangerCategory.PAYMENTS_FINANCIAL, pay.category)

        val del = AccessibilityControlPolicy.evaluateActionSafety(
            config = defaultConfig,
            action = "tap",
            targetLabel = "Delete Account",
            packageName = "com.example.social"
        )
        assertEquals(SafetyDecision.NEEDS_VOICE_CONFIRMATION, del.decision)
        assertEquals(DangerCategory.DESTRUCTIVE_ACTIONS, del.category)

        val send = AccessibilityControlPolicy.evaluateActionSafety(
            config = defaultConfig,
            action = "tap",
            targetLabel = "Send Message",
            packageName = "com.example.chat"
        )
        assertEquals(SafetyDecision.NEEDS_VOICE_CONFIRMATION, send.decision)
        assertEquals(DangerCategory.EXTERNAL_IRREVERSIBLE, send.category)
    }

    @Test
    fun disablingIndividualGuardrail_allowsActionCleanly() {
        val relaxed = defaultConfig.copy(
            categoryEnabled = DangerCategory.values().associateWith { it != DangerCategory.EXTERNAL_IRREVERSIBLE }
        )
        val send = AccessibilityControlPolicy.evaluateActionSafety(
            config = relaxed,
            action = "tap",
            targetLabel = "Send Message",
            packageName = "com.example.chat"
        )
        assertEquals(SafetyDecision.ALLOW, send.decision)
        // Other guardrails remain active
        val del = AccessibilityControlPolicy.evaluateActionSafety(
            config = relaxed,
            action = "tap",
            targetLabel = "Uninstall",
            packageName = "com.example.chat"
        )
        assertEquals(SafetyDecision.NEEDS_VOICE_CONFIRMATION, del.decision)
    }

    @Test
    fun presetSensitiveApps_enforceDefaultBlockAndAskRules() {
        assertEquals(
            AppControlRule.BLOCK,
            AccessibilityControlPolicy.resolveAppRule("com.google.android.apps.nbu.paisa.user", defaultConfig)
        )
        assertEquals(
            AppControlRule.BLOCK,
            AccessibilityControlPolicy.resolveAppRule("com.phonepe.app", defaultConfig)
        )
        assertEquals(
            AppControlRule.BLOCK,
            AccessibilityControlPolicy.resolveAppRule("com.x8bit.bitwarden", defaultConfig)
        )
        assertEquals(
            AppControlRule.ASK,
            AccessibilityControlPolicy.resolveAppRule("com.android.settings", defaultConfig)
        )
        assertEquals(
            AppControlRule.ALLOW,
            AccessibilityControlPolicy.resolveAppRule("com.google.android.youtube", defaultConfig)
        )
    }

    @Test
    fun customAppRule_overridesPresetSafely() {
        val custom = defaultConfig.copy(
            customAppRules = mapOf("com.android.settings" to AppControlRule.BLOCK)
        )
        val verdict = AccessibilityControlPolicy.evaluateActionSafety(
            config = custom,
            action = "tap",
            targetLabel = "Display",
            packageName = "com.android.settings"
        )
        assertEquals(SafetyDecision.BLOCK, verdict.decision)
        assertEquals(AppControlRule.BLOCK, verdict.matchedRule)
    }

    @Test
    fun navigationActions_areAlwaysAllowed() {
        val verdict = AccessibilityControlPolicy.evaluateActionSafety(
            config = defaultConfig,
            action = "back",
            targetLabel = null,
            packageName = "com.phonepe.app"
        )
        assertEquals(SafetyDecision.ALLOW, verdict.decision)
        assertNull(verdict.category)
    }

    @Test
    fun voiceConfirmation_cancelAlwaysBeatsConfirm() {
        assertEquals(VoiceConfirmationDecision.CONFIRM, AccessibilityControlPolicy.classifyVoiceConfirmation("Haan confirm kar do"))
        assertEquals(VoiceConfirmationDecision.CANCEL, AccessibilityControlPolicy.classifyVoiceConfirmation("Ruko cancel"))
        assertEquals(VoiceConfirmationDecision.CANCEL, AccessibilityControlPolicy.classifyVoiceConfirmation("Haan nahi ruko"))
        assertEquals(VoiceConfirmationDecision.NONE, AccessibilityControlPolicy.classifyVoiceConfirmation("What is the weather"))
    }

    @Test
    fun pendingActionExpiry_andSafetyLogCap() {
        val pending = PendingSafetyAction(
            action = "tap",
            targetLabel = "Buy Now",
            text = "",
            direction = "down",
            count = 1,
            x = null,
            y = null,
            packageName = "com.example.shop",
            category = DangerCategory.PAYMENTS_FINANCIAL,
            reason = "Pay guardrail",
            createdAtMs = 1_000L,
            expiresAtMs = 16_000L
        )
        assertFalse(pending.isExpired(15_999L))
        assertTrue(pending.isExpired(16_000L))

        var log = emptyList<SafetyEventLogEntry>()
        for (i in 1..60) {
            log = AccessibilityControlPolicy.appendSafetyLog(
                log,
                SafetyEventLogEntry(
                    timestampMs = i.toLong(),
                    action = "tap",
                    targetLabel = "Btn $i",
                    packageName = "com.test",
                    decision = "BLOCK",
                    categoryId = null,
                    reason = "test"
                )
            )
        }
        assertEquals(HumanAccessibilityConfig.MAX_SAFETY_LOG_ENTRIES, log.size)
        assertEquals(60L, log.first().timestampMs)
    }
}
