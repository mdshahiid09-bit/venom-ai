package com.venomai.free.mood

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomMoodEngineTest {

    @Test
    fun catalogHasExactly25UniqueBuiltInMoodsAnd6FreeMoods() {
        val moods = VenomMoodCatalog.builtInMoods
        assertEquals(25, moods.size)
        assertEquals(25, moods.map { it.id }.distinct().size)
        assertEquals(setOf("normal", "happy", "sad", "angry", "tired", "focus"), VenomMoodCatalog.freeMoodIds)
    }

    @Test
    fun freePlanAllowsFreeMoodsAndLocksPaidMoods() {
        val freeEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE)
        )
        assertFalse(VenomMoodEngine.isPaidUnlocked(freeEnt))

        val base = VenomMoodState(lastActiveLocalDate = "2026-12-16")
        val okRes = VenomMoodEngine.selectMood(base, "khush", isPaidUnlocked = false, todayLocalDate = "2026-12-16")
        assertTrue(okRes is MoodSelectionResult.Success)
        assertEquals("happy", (okRes as MoodSelectionResult.Success).mood.id)

        val lockedRes = VenomMoodEngine.selectMood(base, "romantic", isPaidUnlocked = false, todayLocalDate = "2026-12-16")
        assertTrue(lockedRes is MoodSelectionResult.LockedPaid)
    }

    @Test
    fun paidPlanUnlocksAllMoodsAndCustomStudioUpTo20() {
        val proEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 86_400_000L
            )
        )
        assertTrue(VenomMoodEngine.isPaidUnlocked(proEnt))

        var state = VenomMoodState(lastActiveLocalDate = "2026-12-16")
        val romanticRes = VenomMoodEngine.selectMood(state, "romantic", isPaidUnlocked = true, todayLocalDate = "2026-12-16")
        assertTrue(romanticRes is MoodSelectionResult.Success)
        state = (romanticRes as MoodSelectionResult.Success).updatedState

        // Add 20 custom moods
        for (i in 1..20) {
            val res = VenomMoodEngine.upsertCustomMood(
                state = state,
                isPaidUnlocked = true,
                name = "Custom $i",
                emoji = "🔥",
                stylePrompt = "Style $i",
                accentColorHex = 0xFF38BDF8L
            )
            assertTrue(res is CustomMoodMutationResult.Success)
            state = (res as CustomMoodMutationResult.Success).updatedState
        }
        assertEquals(20, state.customMoods.size)

        // 21st custom mood hits limit
        val overLimit = VenomMoodEngine.upsertCustomMood(
            state = state,
            isPaidUnlocked = true,
            name = "Custom 21",
            emoji = "🔥",
            stylePrompt = "Style 21",
            accentColorHex = 0xFF38BDF8L
        )
        assertTrue(overLimit is CustomMoodMutationResult.LimitReached)
    }

    @Test
    fun planExpiryResetsActivePaidMoodToNormalWithoutDeletingCustomMoods() {
        val custom = CustomMood(
            id = "custom_1",
            name = "Chill Bhai",
            emoji = "🤙",
            stylePrompt = "Chill friendly bhai tone"
        )
        val state = VenomMoodState(
            activeMoodId = "custom_1",
            customMoods = listOf(custom),
            lastActiveLocalDate = "2026-12-16"
        )
        val guarded = VenomMoodEngine.applyLifecycleGuards(
            state = state,
            isPaidUnlocked = false,
            todayLocalDate = "2026-12-16"
        )
        assertEquals("normal", guarded.activeMoodId)
        assertEquals(1, guarded.customMoods.size)
        assertEquals("Chill Bhai", guarded.customMoods.first().name)
    }

    @Test
    fun midnightResetResetsMoodOnNewLocalDate() {
        val state = VenomMoodState(
            activeMoodId = "happy",
            midnightResetEnabled = true,
            lastActiveLocalDate = "2026-12-15"
        )
        val guarded = VenomMoodEngine.applyLifecycleGuards(
            state = state,
            isPaidUnlocked = true,
            todayLocalDate = "2026-12-16"
        )
        assertEquals("normal", guarded.activeMoodId)
        assertEquals("2026-12-16", guarded.lastActiveLocalDate)
    }

    @Test
    fun selfHarmSafetyOverrideAlwaysAppliesAndDetectsCrisisSignals() {
        assertTrue(VenomMoodEngine.containsSelfHarmSignal("I feel like I want to die"))
        assertTrue(VenomMoodEngine.containsSelfHarmSignal("main marna chahta hoon"))
        assertFalse(VenomMoodEngine.containsSelfHarmSignal("aaj bahut khush hoon"))

        val state = VenomMoodState(activeMoodId = "masti")
        val crisisPrompt = VenomMoodEngine.buildMoodPromptBlock(
            state = state,
            isPaidUnlocked = true,
            latestUserText = "I want to end my life"
        )
        assertTrue(crisisPrompt.contains("14416"))
        assertTrue(crisisPrompt.contains("Drop all mood/persona acting"))
        assertNotNull(VenomMoodEngine.resolveMoodByQuery("padhai", state))
    }

    @Test
    fun detectMoodIdFromConversation_detectsClearHinglishAndSkipsNeutralCommands() {
        assertEquals("sad", com.venomai.free.mood.VenomMoodEngine.detectMoodIdFromConversation("yaar aaj bahut dukhi hoon"))
        assertEquals("angry", com.venomai.free.mood.VenomMoodEngine.detectMoodIdFromConversation("dimag kharab ho gaya mera"))
        assertEquals("study", com.venomai.free.mood.VenomMoodEngine.detectMoodIdFromConversation("exam ki taiyari karni hai"))
        assertEquals(null, com.venomai.free.mood.VenomMoodEngine.detectMoodIdFromConversation("torch on karo"))
        assertEquals(null, com.venomai.free.mood.VenomMoodEngine.detectMoodIdFromConversation("time kya hua"))
    }
}
