package com.venomai.free.brain.advance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvanceBrainEngineTest {

    private fun liveContext(
        tempC: Float = 33f,
        isUserSpeaking: Boolean = false,
        isModelSpeaking: Boolean = false
    ) = BrainObservationContext(
        hourOfDay = 21,
        batteryPercent = 72,
        isCharging = false,
        batteryTempCelsius = tempC,
        isLiveVoiceConnected = true,
        isUserSpeaking = isUserSpeaking,
        isModelSpeaking = isModelSpeaking,
        foregroundAppLabel = "WhatsApp"
    )

    @Test
    fun silenceTriggerRespectsConfiguredIntervalAndToggle() {
        val engine = AdvanceBrainEngine(
            AdvanceBrainConfig(enabled = false, silenceIntervalSeconds = 12)
        )
        val mem = BrainMemorySnapshot()
        val ctx = liveContext()

        assertNull(engine.evaluateSilenceTrigger(1_000L, ctx, BrainPersona.FRIEND, mem))

        engine.updateConfig(AdvanceBrainConfig(enabled = true, silenceIntervalSeconds = 12))
        engine.recordUserActivity(1_000L)

        // Too soon (only 5s elapsed)
        assertNull(engine.evaluateSilenceTrigger(6_000L, ctx, BrainPersona.FRIEND, mem))

        // 12s elapsed -> fires
        val directive = engine.evaluateSilenceTrigger(13_000L, ctx, BrainPersona.FRIEND, mem)
        assertNotNull(directive)
        assertEquals(BrainTriggerReason.SILENCE_AUTONOMOUS, directive?.reason)
    }

    @Test
    fun thermalSafetyBlocksAutonomousSpeech() {
        val engine = AdvanceBrainEngine(AdvanceBrainConfig(enabled = true, silenceIntervalSeconds = 10))
        engine.recordUserActivity(1_000L)

        val hotCtx = liveContext(tempC = 41.5f)
        assertNull(engine.evaluateSilenceTrigger(20_000L, hotCtx, BrainPersona.BOSS_ADMIN, BrainMemorySnapshot()))
    }

    @Test
    fun ongoingTopicRecalledFirstDuringSilenceAndPersonaApplied() {
        val store = BrainMemoryStore()
        store.upsertOngoingTopic(
            OngoingTopic(id = "t1", topic = "Guard Mode design review", updatedAtMs = 500L)
        )
        val engine = AdvanceBrainEngine(AdvanceBrainConfig(enabled = true, silenceIntervalSeconds = 10))
        engine.recordUserActivity(1_000L)

        val directive = engine.evaluateSilenceTrigger(12_000L, liveContext(), BrainPersona.GIRLFRIEND, store.current())
        assertNotNull(directive)
        assertEquals(BrainTriggerReason.ONGOING_TOPIC_RECALL, directive?.reason)
        assertTrue(directive!!.promptText.contains("Guard Mode design review"))
        assertTrue(directive.promptText.contains("girlfriend"))
    }

    @Test
    fun settingChangeReactorRespectsCooldown() {
        val engine = AdvanceBrainEngine(
            AdvanceBrainConfig(enabled = true, settingReactionCooldownMs = 6_000L)
        )
        val first = engine.onSettingChanged(10_000L, "Orb Style", "Neon Pulse", liveContext(), BrainPersona.FRIEND, BrainMemorySnapshot())
        assertNotNull(first)
        assertEquals(BrainTriggerReason.SETTING_CHANGED, first?.reason)

        // Within cooldown -> suppressed
        val second = engine.onSettingChanged(12_000L, "Theme", "Dark", liveContext(), BrainPersona.FRIEND, BrainMemorySnapshot())
        assertNull(second)

        // After cooldown -> fires
        val third = engine.onSettingChanged(17_000L, "Theme", "Dark", liveContext(), BrainPersona.FRIEND, BrainMemorySnapshot())
        assertNotNull(third)
    }

    @Test
    fun visualSceneDetectorFiltersSmallNoiseAndRespectsCooldown() {
        val engine = AdvanceBrainEngine(
            AdvanceBrainConfig(enabled = true, visualReactionCooldownMs = 10_000L)
        )
        val mem = BrainMemorySnapshot()
        // First baseline frame
        assertNull(engine.onVisualSceneSample(1_000L, 100, "", liveContext(), BrainPersona.FRIEND, mem))
        // Tiny noise below threshold
        assertNull(engine.onVisualSceneSample(2_000L, 105, "", liveContext(), BrainPersona.FRIEND, mem))
        // Significant change
        val fired = engine.onVisualSceneSample(3_000L, 160, "", liveContext(), BrainPersona.FRIEND, mem)
        assertNotNull(fired)
        assertEquals(BrainTriggerReason.VISUAL_SCENE_CHANGE, fired?.reason)
    }

    @Test
    fun engagementScoreDampensSilenceIntervalAndExportsJsonl() {
        val store = BrainMemoryStore()
        store.recordHabit(HabitEntry(id = "h1", category = "routine", summary = "Codes at night", lastObservedAtMs = 100L))
        repeat(3) { store.recordEngagement(engaged = false) }
        assertEquals(-3, store.current().engagement.score)

        val engine = AdvanceBrainEngine(AdvanceBrainConfig(enabled = true, silenceIntervalSeconds = 10))
        engine.recordUserActivity(1_000L)
        // At -3 score, 10s interval is doubled to 20s
        assertNull(engine.evaluateSilenceTrigger(15_000L, liveContext(), BrainPersona.FRIEND, store.current()))
        assertNotNull(engine.evaluateSilenceTrigger(22_000L, liveContext(), BrainPersona.FRIEND, store.current()))

        store.recordEngagement(engaged = true)
        assertEquals(-2, store.current().engagement.score)

        val jsonl = store.exportJsonl()
        assertTrue(jsonl.contains("\"layer\":\"habit\""))
        assertTrue(jsonl.contains("\"layer\":\"engagement\""))
        assertTrue(jsonl.contains("\"layer\":\"style_profile\""))
        assertFalse(AdvanceBrainEngine.containsRoboticBoilerplate("Hey, kya chal raha hai?"))
        assertTrue(AdvanceBrainEngine.containsRoboticBoilerplate("How can I help you today?"))
    }

    @Test
    fun importJsonlParsesValidLinesSkipsCorruptAndSupportsReplace() {
        val store = BrainMemoryStore()
        val payload = listOf(
            """{"layer":"habit","id":"h1","category":"routine","summary":"Morning run","confidence":0.8,"lastObservedAtMs":200}""",
            """NOT_VALID_JSON_LINE""",
            """{"layer":"ongoing_topic","id":"t1","topic":"Phase 2 UI","status":"open","updatedAtMs":300}""",
            """{"layer":"engagement","score":4,"engagedCount":5,"ignoredCount":1}""",
            """{"layer":"style_profile","preferredVibe":"playful_hinglish","humorLevel":4,"warmthLevel":3,"prefersShortReplies":true}"""
        ).joinToString("\n")
        val imported = store.importJsonl(payload, replaceExisting = true)
        assertEquals(4, imported)
        assertEquals(1, store.current().habits.size)
        assertEquals("Morning run", store.current().habits.first().summary)
        assertEquals(1, store.current().ongoingTopics.size)
        assertEquals(4, store.current().engagement.score)
        assertEquals("playful_hinglish", store.current().styleProfile.preferredVibe)
    }
}
