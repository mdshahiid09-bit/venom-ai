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

    @Test
    fun parseQuotaRingMetrics_parsesRealAgy164TsvWithoutInversion() {
        val rawTsv = """
            Gemini Models	Weekly Limit Remaining	71%	2026-12-31T10:03:29Z
            Gemini Models	Five Hour Limit Remaining	50%	2026-12-25T07:32:59Z
        """.trimIndent()
        val nowMs = 1798171800000L // 2026-12-25T04:10:00Z
        val (weekly, fiveHour) = AgyReferencePreferences.parseQuotaRingMetrics(emptyList(), rawTsv, nowMs)
        assertEquals(71, weekly?.remainingPercent)
        assertEquals(50, fiveHour?.remainingPercent)
        assertTrue(weekly?.resetText?.startsWith("Resets in ") == true)
        assertTrue(fiveHour?.resetText?.startsWith("Resets in ") == true)
    }

    @Test
    fun parseQuotaRingMetrics_returnsNullForNonNumericLines() {
        val nonNumeric = listOf(AgyQuotaMetric("Plan", "Active • no numeric limit", null))
        val (weekly, fiveHour) = AgyReferencePreferences.parseQuotaRingMetrics(nonNumeric)
        assertNull(weekly)
        assertNull(fiveHour)
    }

    @Test
    fun profileInfo_usesRealNameAndInitialNotGenericG() {
        val p = AgyProfileInfo(email = "shahid.khan@example.com", displayName = "Shahid Khan")
        assertEquals("Shahid", p.firstName)
        assertEquals("Shahid Khan", p.bestDisplayName)
        assertEquals("S", p.avatarInitial)

        val emailOnly = AgyProfileInfo(email = "ali@example.com")
        assertEquals("Ali", emailOnly.firstName)
        assertEquals("A", emailOnly.avatarInitial)
    }

    @Test
    fun groupAgyModelsByFamily_groupsHeliumAnd4HydrogenSortedByEffort() {
        val grouped = groupAgyModelsByFamily(
            listOf(
                "gemini-helium-high",
                "gemini-helium-low",
                "gemini-4-hydrogen-xhigh",
                "gemini-4-hydrogen-medium",
                "gemini-helium-xhigh",
                "gemini-4-hydrogen-low",
                "gemini-helium-medium",
                "gemini-4-hydrogen-high"
            )
        )
        assertEquals(2, grouped.size)
        assertEquals("Helium", grouped[0].first)
        assertEquals(listOf("Low", "Medium", "High", "XHigh"), grouped[0].second.map { it.effortLabel })
        assertEquals("4-Hydrogen", grouped[1].first)
        assertEquals(listOf("Low", "Medium", "High", "XHigh"), grouped[1].second.map { it.effortLabel })
    }

    @Test
    fun isImageGenerationPrompt_matchesRealRequestsAndSkipsCodeQuestions() {
        assertTrue(isImageGenerationPrompt("create a car image"))
        assertTrue(isImageGenerationPrompt("generate a photorealistic sunset wallpaper"))
        assertTrue(isImageGenerationPrompt("ek car ki photo banao"))
        assertEquals(false, isImageGenerationPrompt("add an html img tag for a car image"))
        assertEquals(false, isImageGenerationPrompt("resize this image in kotlin"))
        assertEquals(false, isImageGenerationPrompt("hello how are you"))
    }
}
