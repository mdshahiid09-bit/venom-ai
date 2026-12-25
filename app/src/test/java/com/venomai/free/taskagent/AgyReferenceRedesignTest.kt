package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyReferenceRedesignTest {

    @Test
    fun resolveGreetingForHour_coversMorningAfternoonEvening() {
        assertEquals("Morning, Shahid", AgyReferencePreferences.resolveGreetingForHour(8, "Shahid"))
        assertEquals("Afternoon, Shahid", AgyReferencePreferences.resolveGreetingForHour(14, "Shahid"))
        assertEquals("Evening, Shahid", AgyReferencePreferences.resolveGreetingForHour(21, "Shahid"))
        assertEquals("Morning, Creator", AgyReferencePreferences.resolveGreetingForHour(6, ""))
    }

    @Test
    fun extractProjectName_handlesEmptyAndNestedPaths() {
        assertEquals("No project", AgyReferencePreferences.extractProjectName(""))
        assertEquals("venom-ai", AgyReferencePreferences.extractProjectName("/storage/emulated/0/VenomProjects/venom-ai/"))
    }

    @Test
    fun parseQuotaRingMetrics_returnsHonestNullWhenMissingAndRealRemainingWhenPresent() {
        val empty = AgyReferencePreferences.parseQuotaRingMetrics(emptyList())
        assertNull(empty.first)
        assertNull(empty.second)

        val real = listOf(
            AgyQuotaMetric("Weekly limit", "78% remaining, resets in 4d", 78),
            AgyQuotaMetric("Five hour limit", "40% used, resets in 2h", 40)
        )
        val (weekly, fiveHour) = AgyReferencePreferences.parseQuotaRingMetrics(real)
        assertEquals(78, weekly?.remainingPercent)
        assertEquals(60, fiveHour?.remainingPercent)
        assertTrue(weekly?.resetText?.contains("4d") == true)
    }

    @Test
    fun mergeToolPermissionIntoSettingsJson_preservesExistingKeys() {
        val merged = AgyReferencePreferences.mergeToolPermissionIntoSettingsJson(
            existingJson = """{"model":"gemini-helium-high","sandbox":true}""",
            permission = AgyToolPermission.STRICT
        )
        assertTrue(merged.contains("\"model\": \"gemini-helium-high\""))
        assertTrue(merged.contains("\"toolPermission\": \"strict\""))
        assertEquals(AgyToolPermission.STRICT, AgyReferencePreferences.readToolPermissionFromSettingsJson(merged))
    }
}
