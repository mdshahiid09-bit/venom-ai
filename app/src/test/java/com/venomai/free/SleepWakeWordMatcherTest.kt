package com.venomai.free

import com.venomai.free.brain.SleepWakeWordMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepWakeWordMatcherTest {

    @Test
    fun matchesSplitStreamingChunksForHeyVenom() {
        val matcher = SleepWakeWordMatcher(windowMs = 4_000L)
        assertFalse(matcher.appendChunkAndCheckWake("Hey", nowMs = 1_000L))
        assertTrue(matcher.appendChunkAndCheckWake("Venom", nowMs = 1_600L))
    }

    @Test
    fun matchesDevanagariAndPhoneticWakeVariants() {
        val matcher = SleepWakeWordMatcher()
        assertFalse(matcher.appendChunkAndCheckWake("हे", nowMs = 1_000L))
        assertTrue(matcher.appendChunkAndCheckWake("वेनम", nowMs = 1_400L))

        assertTrue(matcher.appendChunkAndCheckWake("जाग जाओ", nowMs = 2_000L))
        assertTrue(matcher.appendChunkAndCheckWake("hey venam", nowMs = 3_000L))
        assertTrue(matcher.appendChunkAndCheckWake("uth jaao", nowMs = 4_000L))
    }

    @Test
    fun ignoresRandomBackgroundSpeechAndExpiresOldChunks() {
        val matcher = SleepWakeWordMatcher(windowMs = 4_000L)
        assertFalse(matcher.appendChunkAndCheckWake("kya haal hai bhai", nowMs = 1_000L))
        assertFalse(matcher.appendChunkAndCheckWake("paani lekar aao", nowMs = 2_000L))
        assertFalse(matcher.appendChunkAndCheckWake("Hey", nowMs = 3_000L))
        // After 5 seconds (> 4s window), old "Hey" expires and random word does not wake
        assertFalse(matcher.appendChunkAndCheckWake("bhai", nowMs = 8_500L))
    }
}
