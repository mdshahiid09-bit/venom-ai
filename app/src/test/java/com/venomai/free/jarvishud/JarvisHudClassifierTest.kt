package com.venomai.free.jarvishud

import com.venomai.free.data.model.ExactLocationCardState
import com.venomai.free.data.model.SearchSourceLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisHudClassifierTest {

    @Test
    fun parseOpenMeteoJson_extractsCurrentAndFourHourlySlots() {
        val sample = """
            {
              "current": {
                "temperature_2m": 26.4,
                "relative_humidity_2m": 72,
                "wind_speed_10m": 13.7,
                "weather_code": 61
              },
              "hourly": {
                "time": ["2026-12-21T13:00", "2026-12-21T14:00", "2026-12-21T15:00", "2026-12-21T16:00", "2026-12-21T17:00"],
                "temperature_2m": [27.0, 26.0, 25.0, 24.0, 23.0],
                "weather_code": [61, 61, 2, 2, 3]
              }
            }
        """.trimIndent()

        val parsed = JarvisHudLiveDataEngine.parseOpenMeteoJson(sample, "New Delhi")
        assertNotNull(parsed)
        assertEquals(26, parsed!!.tempC)
        assertEquals("LIGHT RAIN", parsed.conditionLabel)
        assertEquals(JarvisWeatherKind.RAIN, parsed.kind)
        assertEquals(72, parsed.humidityPct)
        assertEquals(14, parsed.windKph)
        assertEquals(4, parsed.hourly.size)
        assertEquals("14:00", parsed.hourly[0].hourLabel)
        assertEquals(26, parsed.hourly[0].tempC)
        assertEquals("17:00", parsed.hourly[3].hourLabel)
    }

    @Test
    fun parseOpenMeteoJson_returnsNullOnMalformedJson() {
        assertNull(JarvisHudLiveDataEngine.parseOpenMeteoJson("{bad", "X"))
    }

    @Test
    fun fromLocationCard_formatsExactVillageAndCoordinates() {
        val loc = ExactLocationCardState(
            status = "OK",
            formattedLocation = "Rampur, Patna, Bihar",
            village = "Rampur",
            city = "Patna",
            state = "Bihar",
            latitude = 25.5941,
            longitude = 85.1376,
            accuracyMeters = 14,
            provider = "gps",
            mapsUrl = "https://maps.google.com/?q=25.5941,85.1376"
        )
        val card = JarvisHudCardClassifier.fromLocationCard(loc, id = "loc_1")
        assertEquals(JarvisHudCardType.LOCATION, card.type)
        assertEquals("RAMPUR, PATNA", card.title)
        assertEquals("25.5941° N, 85.1376° E", card.subtitle)
        assertFalse(card.isError)
        assertTrue(card.isLiveIndicator)
    }

    @Test
    fun fromWebGrounding_deduplicatesSourcesAndExtractsDomain() {
        val card = JarvisHudCardClassifier.fromWebGrounding(
            searchQueries = listOf("SpaceX Starship update"),
            sources = listOf(
                SearchSourceLink("Reuters", "https://www.reuters.com/science/starship"),
                SearchSourceLink("Reuters Dup", "https://www.reuters.com/science/starship"),
                SearchSourceLink("NASA", "https://nasa.gov/mission")
            ),
            summaryText = "Flight completed cleanly."
        )
        assertNotNull(card)
        assertEquals(2, card!!.sources.size)
        assertEquals("reuters.com", JarvisHudCardClassifier.extractDomain(card.sources[0].url))
        assertTrue(card.isLiveIndicator)
    }

    @Test
    fun fromToolResult_extractsSystemMetricsAndFlagsAlerts() {
        val card = JarvisHudCardClassifier.fromToolResult(
            toolName = "get_device_info",
            args = emptyMap(),
            responseText = "Battery: 12%, Temp: 42°C, RAM: 91%",
            chatNotice = "Device diagnostics",
            isError = false
        )
        assertNotNull(card)
        assertEquals(JarvisHudCardType.SYSTEM_INFO, card!!.type)
        val bat = card.metrics.first { it.label == "BAT" }
        val tmp = card.metrics.first { it.label == "TMP" }
        val ram = card.metrics.first { it.label == "RAM" }
        assertTrue(bat.isAlert)
        assertTrue(tmp.isAlert)
        assertTrue(ram.isAlert)
    }

    @Test
    fun fromToolResult_skipsSilentInternalTools() {
        assertNull(
            JarvisHudCardClassifier.fromToolResult("remember", emptyMap(), "Saved", "ok", false)
        )
    }

    @Test
    fun themeGating_fallsBackToCyanVioletForFreePlan() {
        val cfg = JarvisHudConfig(themeId = JarvisHudThemePreset.ROYAL_GOLD.id)
        assertEquals(JarvisHudThemePreset.CYAN_VIOLET, cfg.resolvedTheme(isPaidPlan = false))
        assertEquals(JarvisHudThemePreset.ROYAL_GOLD, cfg.resolvedTheme(isPaidPlan = true))
    }

    @Test
    fun missionSteps_tracksStartAndFinishCappedAtThree() {
        JarvisHudRepository.clearMissionSteps()
        JarvisHudRepository.recordMissionStepStarted("s1", "get_battery")
        JarvisHudRepository.recordMissionStepFinished("s1", isError = false)
        JarvisHudRepository.recordMissionStepStarted("s2", "get_exact_location")
        JarvisHudRepository.recordMissionStepStarted("s3", "web_search_tool")
        JarvisHudRepository.recordMissionStepStarted("s4", "set_torch")

        val steps = JarvisHudRepository.missionStepsFlow.value
        assertEquals(3, steps.size)
        assertEquals(JarvisMissionState.ACTIVE, steps.last().state)
        JarvisHudRepository.clearMissionSteps()
    }

    @Test
    fun sanitizeAppLabel_mapsKnownMessagingApps() {
        assertEquals("WhatsApp", JarvisHudCardClassifier.sanitizeAppLabel("com.whatsapp"))
        assertEquals("Telegram", JarvisHudCardClassifier.sanitizeAppLabel("org.telegram.messenger"))
    }
}
