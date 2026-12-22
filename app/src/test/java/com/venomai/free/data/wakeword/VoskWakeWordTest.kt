package com.venomai.free.data.wakeword

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class VoskWakeWordTest {

    @Test
    fun wakeWordMatcherDetectsExactHeyVenomOnly() {
        assertTrue(WakeWordMatcher.isWakePhraseMatch("hey venom"))
        assertTrue(WakeWordMatcher.isWakePhraseMatch("Hey Venom"))
        assertTrue(WakeWordMatcher.isWakePhraseMatch("हे वेनम"))
        assertTrue(WakeWordMatcher.isWakePhraseMatch("[unk] hey venom"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("hi venom"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("ok venom"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("hey venum"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("hey venom kya haal hai"))
    }

    @Test
    fun wakeWordMatcherRejectsFalseTriggersFromTvMusicAndIsolatedWords() {
        assertFalse(WakeWordMatcher.isWakePhraseMatch(""))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("[unk]"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("venom"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("spider man venom movie trailer"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("hey google play music"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("hello there how are you"))
    }

    @Test
    fun wakeWordMatcherEnforcesCooldownAgainstRepeatedTriggers() {
        val t0 = 10_000L
        assertTrue(WakeWordMatcher.shouldTriggerWake("hey venom", nowMs = t0, lastTriggerAtMs = 0L))
        // Repeated partial/final within 3000ms cooldown must be ignored
        assertFalse(WakeWordMatcher.shouldTriggerWake("hey venom", nowMs = t0 + 800L, lastTriggerAtMs = t0))
        assertFalse(WakeWordMatcher.shouldTriggerWake("hey venom", nowMs = t0 + 2999L, lastTriggerAtMs = t0))
        // Allowed again after cooldown expires
        assertTrue(WakeWordMatcher.shouldTriggerWake("hey venom", nowMs = t0 + 3001L, lastTriggerAtMs = t0))
    }

    @Test
    fun voskJsonExtractorParsesPartialAndFinalOutputs() {
        assertEquals("hey venom", WakeWordMatcher.extractTextFromVoskJson("""{"partial": "hey venom"}""", isPartial = true))
        assertEquals("hey venom", WakeWordMatcher.extractTextFromVoskJson("""{"text": "hey venom"}""", isPartial = false))
        assertEquals("", WakeWordMatcher.extractTextFromVoskJson("""{"partial": ""}""", isPartial = true))
        assertEquals("", WakeWordMatcher.extractTextFromVoskJson("not-json", isPartial = false))
    }

    @Test
    fun voskWordStatsParserHandlesPartialAndOutOfOrderTimestampsSafely() {
        val sample = """
            {
              "text": "hey venom",
              "result": [
                {"word": "hey", "conf": 0.9, "start": 0.5, "end": 0.8},
                {"word": "[unk]", "conf": 0.1, "start": 0.8, "end": 0.9},
                {"word": "venom", "conf": 0.95, "start": 0.4}
              ]
            }
        """.trimIndent()
        val parsed = WakeWordMatcher.parseVoskDetailedResult(sample)
        assertEquals("hey venom", parsed.text)
        assertEquals(1, parsed.unkCount)
        assertEquals(0.4f, parsed.durationSec, 0.01f)
        assertTrue(parsed.hasWordStats)
    }

    @Test
    fun voskModelManagerRejectsMissingAndEmptyFakeModelsAndAcceptsValidStructure() {
        val tempRoot = createTempDirectory("vosk_test").toFile()
        try {
            // 1. Missing directory
            val missing = VoskModelManager.validateModelDir(File(tempRoot, "non_existent"))
            assertEquals(VoskModelHealth.MISSING, missing.health)

            // 2. Empty/fake stub files must be rejected as CORRUPT
            val fakeDir = File(tempRoot, "fake_model").apply {
                File(this, "am").mkdirs()
                File(this, "conf").mkdirs()
                File(this, "graph").mkdirs()
                File(this, "am/final.mdl").writeText("fake")
                File(this, "conf/model.conf").writeText("mfcc=true\n")
                File(this, "graph/Gr.fst").writeText("stub")
            }
            val fakeResult = VoskModelManager.validateModelDir(fakeDir)
            assertEquals(VoskModelHealth.CORRUPT, fakeResult.health)

            // 3. Valid structure with real-sized binary payload (>100KB final.mdl) + nested folder resolution
            val validParent = File(tempRoot, "nested_parent")
            val validNested = File(validParent, VoskModelManager.MODEL_DIR_NAME).apply {
                File(this, "am").mkdirs()
                File(this, "conf").mkdirs()
                File(this, "graph").mkdirs()
                File(this, "am/final.mdl").writeBytes(ByteArray(150_000) { 1 })
                File(this, "conf/model.conf").writeText("--endpoint.silence-phones=1:2:3\n")
                File(this, "graph/Gr.fst").writeBytes(ByteArray(1024) { 2 })
            }
            val validResult = VoskModelManager.validateModelDir(validParent, "UnitTest")
            assertEquals(VoskModelHealth.READY, validResult.health)
            assertEquals(validNested.canonicalPath, validResult.modelDir?.canonicalPath)
            assertTrue(validResult.sizeMb > 0.1)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun offlineWakeCommandParserMapsSupportedCommandsAndRejectsUnsupported() {
        val torchOn = OfflineWakeCommandParser.parse("turn torch on")
        assertNotNull(torchOn)
        assertEquals("set_torch", torchOn?.toolName)
        assertEquals(true, torchOn?.argsMap?.get("enabled"))

        val battery = OfflineWakeCommandParser.parse("check battery level")
        assertNotNull(battery)
        assertEquals("get_battery", battery?.toolName)

        val time = OfflineWakeCommandParser.parse("what is the time")
        assertNotNull(time)
        assertEquals("get_time", time?.toolName)

        val mute = OfflineWakeCommandParser.parse("mute volume")
        assertNotNull(mute)
        assertEquals("mute_on_off_tool", mute?.toolName)

        assertNull(OfflineWakeCommandParser.parse("[unk]"))
        assertNull(OfflineWakeCommandParser.parse("tell me a long story about quantum physics"))
    }

    @Test
    fun voiceCloseCommandsMatchEnglishHinglishAndDevanagari() {
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("sleep"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("So jao please"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("ok band ho jao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("sleep mode"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("chale jao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("band karo!"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("bye"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("good night."))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("सो जाओ"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("बंद हो जाओ"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("चले जाओ"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("बंद करो"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("गुड नाइट"))
    }

    @Test
    fun voiceCloseCommandsRejectSubstringsInsideUnrelatedWords() {
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("I am asleep right now"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("sleeping beauty"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("goodbye party"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("play music"))
    }

    @Test
    fun wakeSensitivityMapsExactVadRmsThresholds() {
        assertEquals(600, WakeSensitivity.fromId("LOW").rmsThreshold)
        assertEquals(300, WakeSensitivity.fromId("MEDIUM").rmsThreshold)
        assertEquals(120, WakeSensitivity.fromId("HIGH").rmsThreshold)
        assertEquals(WakeSensitivity.MEDIUM, WakeSensitivity.fromId("unknown"))
    }

    @Test
    fun strictAntiMediaVerificationRejectsFalseTriggers() {
        val validJson = """{"result":[{"conf":0.93,"end":0.42,"start":0.10,"word":"hey"},{"conf":0.89,"end":0.86,"start":0.44,"word":"venom"}],"text":"hey venom"}"""
        val validParsed = WakeWordMatcher.parseVoskDetailedResult(validJson)
        assertTrue(WakeWordMatcher.isVerifiedHeyVenomTrigger(validParsed).first)

        // Asymmetric confidence: "hey" high, "venom" low (music/speech false match)
        val weakVenomJson = """{"result":[{"conf":0.96,"end":0.40,"start":0.10,"word":"hey"},{"conf":0.25,"end":0.80,"start":0.42,"word":"venom"}],"text":"hey venom"}"""
        assertFalse(WakeWordMatcher.isVerifiedHeyVenomTrigger(WakeWordMatcher.parseVoskDetailedResult(weakVenomJson)).first)

        // Continuous video dialogue with multiple [unk] tokens
        val videoChatterJson = """{"result":[{"conf":1.0,"end":0.2,"start":0.0,"word":"[unk]"},{"conf":1.0,"end":0.4,"start":0.2,"word":"[unk]"},{"conf":0.92,"end":0.7,"start":0.4,"word":"hey"},{"conf":0.90,"end":1.0,"start":0.7,"word":"venom"}],"text":"[unk] [unk] hey venom"}"""
        assertFalse(WakeWordMatcher.isVerifiedHeyVenomTrigger(WakeWordMatcher.parseVoskDetailedResult(videoChatterJson)).first)

        // Distractor words added to grammar must never trigger
        assertFalse(WakeWordMatcher.isWakePhraseMatch("hey man"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("heaven"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("seven"))
        assertFalse(WakeWordMatcher.isWakePhraseMatch("hai na"))

        // Too-short music beat (< 0.30s)
        val beatJson = """{"result":[{"conf":0.92,"end":0.18,"start":0.10,"word":"hey"},{"conf":0.91,"end":0.24,"start":0.19,"word":"venom"}],"text":"hey venom"}"""
        assertFalse(WakeWordMatcher.isVerifiedHeyVenomTrigger(WakeWordMatcher.parseVoskDetailedResult(beatJson)).first)
    }
}
