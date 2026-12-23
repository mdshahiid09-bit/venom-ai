package com.venomai.free.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalGreetingPolicyTest {

    @Test
    fun resolveDayWindow_coversAllBoundaryHours() {
        assertEquals(DayGreetingWindow.LATE_NIGHT, NaturalGreetingPolicy.resolveDayWindow(0))
        assertEquals(DayGreetingWindow.LATE_NIGHT, NaturalGreetingPolicy.resolveDayWindow(4))
        assertEquals(DayGreetingWindow.MORNING, NaturalGreetingPolicy.resolveDayWindow(5))
        assertEquals(DayGreetingWindow.MORNING, NaturalGreetingPolicy.resolveDayWindow(11))
        assertEquals(DayGreetingWindow.AFTERNOON, NaturalGreetingPolicy.resolveDayWindow(12))
        assertEquals(DayGreetingWindow.AFTERNOON, NaturalGreetingPolicy.resolveDayWindow(16))
        assertEquals(DayGreetingWindow.EVENING, NaturalGreetingPolicy.resolveDayWindow(17))
        assertEquals(DayGreetingWindow.EVENING, NaturalGreetingPolicy.resolveDayWindow(21))
        assertEquals(DayGreetingWindow.LATE_NIGHT, NaturalGreetingPolicy.resolveDayWindow(22))
        assertEquals(DayGreetingWindow.LATE_NIGHT, NaturalGreetingPolicy.resolveDayWindow(23))
    }

    @Test
    fun buildAdminGreetingDirective_removesHardcodedExampleAndBansRepetition() {
        val directive = NaturalGreetingPolicy.buildAdminGreetingDirective("Shahid", hourOfDay = 9)
        assertFalse(directive.contains("bataiye kya karna hai", ignoreCase = true))
        assertTrue(directive.contains("NEVER repeat", ignoreCase = true))
        assertTrue(directive.contains("systems ready", ignoreCase = true))
        assertTrue(directive.contains("morning", ignoreCase = true))
        assertTrue(directive.contains("mid-conversation", ignoreCase = true))
        assertTrue(directive.contains("Shahid"))
    }

    @Test
    fun buildUserGreetingDirective_handlesRegularAndGirlfriendModes() {
        val regular = NaturalGreetingPolicy.buildUserGreetingDirective(girlfriendModeActive = false, hourOfDay = 23)
        val gf = NaturalGreetingPolicy.buildUserGreetingDirective(girlfriendModeActive = true, hourOfDay = 23)

        assertTrue(regular.contains("NEVER repeat", ignoreCase = true))
        assertTrue(regular.contains("late night", ignoreCase = true))
        assertTrue(regular.contains("mid-conversation", ignoreCase = true))
        assertTrue(gf.contains("phone-call", ignoreCase = true))
        assertTrue(gf.contains("late night", ignoreCase = true))
    }

    @Test
    fun buildWakeWordGreetingPrompt_removesFixedQuotesAndPreservesVisionHint() {
        val prompt = NaturalGreetingPolicy.buildWakeWordGreetingPrompt(" [VISION OK]", hourOfDay = 18)
        assertFalse(prompt.contains("Haan bolo", ignoreCase = true))
        assertFalse(prompt.contains("Listening", ignoreCase = true))
        assertTrue(prompt.contains("evening", ignoreCase = true))
        assertTrue(prompt.endsWith(" [VISION OK]"))
    }
}
