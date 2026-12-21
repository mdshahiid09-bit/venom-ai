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
    fun parseOpenMeteoJson_extractsCurrentAndFourHourlySlotsWithNightFlags() {
        val sample = """
            {
              "current": {
                "temperature_2m": 26.4,
                "relative_humidity_2m": 72,
                "wind_speed_10m": 13.7,
                "weather_code": 61
              },
              "hourly": {
                "time": ["2026-12-21T17:00", "2026-12-21T18:00", "2026-12-21T19:00", "2026-12-21T20:00", "2026-12-21T21:00"],
                "temperature_2m": [27.0, 26.0, 25.0, 24.0, 23.0],
                "weather_code": [61, 61, 0, 2, 3]
              }
            }
        """.trimIndent()

        val parsed = JarvisHudLiveDataEngine.parseOpenMeteoJson(sample, "New Delhi")
        assertNotNull(parsed)
        assertEquals(26, parsed!!.tempC)
        assertEquals("LIGHT RAIN", parsed.conditionLabel)
        assertEquals(JarvisWeatherKind.RAIN, parsed.kind)
        assertEquals(4, parsed.hourly.size)
        assertEquals("18:00", parsed.hourly[0].hourLabel)
        assertFalse(parsed.hourly[0].isNight)
        assertEquals("19:00", parsed.hourly[1].hourLabel)
        assertTrue(parsed.hourly[1].isNight)
        assertTrue(parsed.hourly[3].isNight)
    }

    @Test
    fun parseOpenMeteoJson_returnsNullOnMalformedJson() {
        assertNull(JarvisHudLiveDataEngine.parseOpenMeteoJson("{bad", "X"))
    }

    @Test
    fun extractOgImageAndWikipediaThumbnail_acceptOnlySafeHttpsUrls() {
        val validHtml = """<html><head><meta property="og:image" content="https://example.com/photo.jpg?a=1&amp;b=2" /></head></html>"""
        assertEquals("https://example.com/photo.jpg?a=1&b=2", JarvisHudLiveDataEngine.extractOgImageUrl(validHtml))

        val reversedHtml = """<meta content="https://cdn.example.org/pic.png" name="twitter:image">"""
        assertEquals("https://cdn.example.org/pic.png", JarvisHudLiveDataEngine.extractOgImageUrl(reversedHtml))

        val httpHtml = """<meta property="og:image" content="http://insecure.example.com/pic.jpg">"""
        assertEquals("", JarvisHudLiveDataEngine.extractOgImageUrl(httpHtml))
        assertEquals("", JarvisHudLiveDataEngine.extractOgImageUrl("<html>no meta here</html>"))
        assertEquals("", JarvisHudLiveDataEngine.extractOgImageUrl(null))

        val wikiJson = """{"title":"India","thumbnail":{"source":"https://upload.wikimedia.org/india.jpg"}}"""
        assertEquals("https://upload.wikimedia.org/india.jpg", JarvisHudLiveDataEngine.extractWikipediaThumbnailUrl(wikiJson))

        val wikiHttp = """{"thumbnail":{"source":"http://upload.wikimedia.org/india.jpg"}}"""
        assertEquals("", JarvisHudLiveDataEngine.extractWikipediaThumbnailUrl(wikiHttp))
        assertEquals("", JarvisHudLiveDataEngine.extractWikipediaThumbnailUrl("{broken"))
    }

    @Test
    fun storageRamFormattingAndAlertThresholds_areAccurate() {
        val total = 100L * 1024L * 1024L * 1024L // 100 GiB
        val used = 91L * 1024L * 1024L * 1024L
        val (usedGb, totalGb, pct) = JarvisHudCardClassifier.formatGbPair(used, total)
        assertEquals(91.0f, usedGb, 0.05f)
        assertEquals(100.0f, totalGb, 0.05f)
        assertEquals(91, pct)
        assertEquals("91.0 GB", JarvisHudCardClassifier.formatGb(usedGb))

        assertTrue(JarvisHudCardClassifier.isBatteryAlert(15))
        assertFalse(JarvisHudCardClassifier.isBatteryAlert(16))
        assertTrue(JarvisHudCardClassifier.isTempAlert(40f))
        assertFalse(JarvisHudCardClassifier.isTempAlert(39.9f))
        assertTrue(JarvisHudCardClassifier.isRamAlert(88))
        assertFalse(JarvisHudCardClassifier.isRamAlert(87))
        assertTrue(JarvisHudCardClassifier.isStorageAlert(90))
        assertFalse(JarvisHudCardClassifier.isStorageAlert(89))
    }

    @Test
    fun nightHourAndWeatherKindInference_handleDayNightAndConditions() {
        assertTrue(JarvisHudCardClassifier.isNightHour(19))
        assertTrue(JarvisHudCardClassifier.isNightHour(0))
        assertTrue(JarvisHudCardClassifier.isNightHour(5))
        assertFalse(JarvisHudCardClassifier.isNightHour(6))
        assertFalse(JarvisHudCardClassifier.isNightHour(12))
        assertFalse(JarvisHudCardClassifier.isNightHour(18))

        assertEquals(JarvisWeatherKind.CLEAR, JarvisHudCardClassifier.inferWeatherKindFromText("Sunny and clear"))
        assertEquals(JarvisWeatherKind.RAIN, JarvisHudCardClassifier.inferWeatherKindFromText("Light drizzle expected"))
        assertEquals(JarvisWeatherKind.STORM, JarvisHudCardClassifier.inferWeatherKindFromText("Severe thunderstorm"))
        assertEquals(JarvisWeatherKind.SNOW, JarvisHudCardClassifier.inferWeatherKindFromText("Light snow"))
        assertEquals(JarvisWeatherKind.FOG, JarvisHudCardClassifier.inferWeatherKindFromText("Morning haze"))
    }

    @Test
    fun defaultConfig_disablesAutoFadeAndEnablesArcReactorFx() {
        val cfg = JarvisHudConfig()
        assertEquals(0, cfg.autoFadeSeconds)
        assertTrue(cfg.arcReactorFxEnabled)
        assertEquals(JarvisHudDisplayMode.CORNER_HUD, cfg.displayMode)

        val toggled = cfg.copy(arcReactorFxEnabled = false, autoFadeSeconds = 12)
        assertFalse(toggled.arcReactorFxEnabled)
        assertEquals(12, toggled.autoFadeSeconds)
        assertEquals(5, cfg.configVersion)
    }

    @Test
    fun normalizeEntitySearchQuery_stripsHinglishStopWordsAndPunctuation() {
        assertEquals("India PM", JarvisHudCardClassifier.normalizeEntitySearchQuery("India ka PM kaun hai?"))
        assertEquals("SpaceX Starship", JarvisHudCardClassifier.normalizeEntitySearchQuery("Hey Venom, SpaceX Starship latest news batao!"))
        assertEquals("Taj Mahal", JarvisHudCardClassifier.normalizeEntitySearchQuery("Taj Mahal ke baare mein dikhao"))
    }

    @Test
    fun extractOgImageUrl_handlesSecureRelativeProtocolAndJsonLd() {
        val secureOg = """<meta property="og:image:secure_url" content="https://img.example.com/hero.webp">"""
        assertEquals("https://img.example.com/hero.webp", JarvisHudLiveDataEngine.extractOgImageUrl(secureOg))

        val twSrc = """<meta name="twitter:image:src" content="https://cdn.example.net/card.jpg">"""
        assertEquals("https://cdn.example.net/card.jpg", JarvisHudLiveDataEngine.extractOgImageUrl(twSrc))

        val relOg = """<meta property="og:image" content="/assets/cover.png">"""
        assertEquals("https://example.org/assets/cover.png", JarvisHudLiveDataEngine.extractOgImageUrl(relOg, "https://example.org/news/1"))

        val protoRel = """<meta property="og:image" content="//cdn.example.org/photo.jpg">"""
        assertEquals("https://cdn.example.org/photo.jpg", JarvisHudLiveDataEngine.extractOgImageUrl(protoRel))

        val jsonLd = """<script type="application/ld+json">{"@type":"NewsArticle","image":["https://media.example.com/story.jpg"]}</script>"""
        assertEquals("https://media.example.com/story.jpg", JarvisHudLiveDataEngine.extractOgImageUrl(jsonLd))

        val dataUri = """<meta property="og:image" content="data:image/png;base64,abc">"""
        assertEquals("", JarvisHudLiveDataEngine.extractOgImageUrl(dataUri))
    }

    @Test
    fun extractWikipediaSearchResult_prefersResultWithHttpsThumbnail() {
        val payload = """
            {
              "query": {
                "pages": {
                  "1": { "index": 1, "title": "PM List", "extract": "List page without photo." },
                  "2": {
                    "index": 2,
                    "title": "Narendra Modi",
                    "extract": "Prime Minister of India since 2014.",
                    "thumbnail": { "source": "https://upload.wikimedia.org/modi.jpg" }
                  }
                }
              }
            }
        """.trimIndent()
        val parsed = JarvisHudLiveDataEngine.extractWikipediaSearchResult(payload)
        assertNotNull(parsed)
        assertEquals("Narendra Modi", parsed!!.resolvedTitle)
        assertEquals("https://upload.wikimedia.org/modi.jpg", parsed.imageUrl)
        assertEquals("en.wikipedia.org", parsed.resolvedDomain)
        assertEquals("https://en.wikipedia.org/wiki/Narendra_Modi", parsed.resolvedUrl)
        assertNull(JarvisHudLiveDataEngine.extractWikipediaSearchResult("{malformed"))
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
    fun floatingDefaultConfig_disablesFullScreenFlagsAndClampsBounds() {
        val cfg = JarvisHudConfig()
        assertEquals(JarvisHudDisplayMode.CORNER_HUD, cfg.displayMode)
        assertEquals(JarvisHudDisplayMode.CORNER_HUD, JarvisHudDisplayMode.fromId("unknown_mode"))
        assertFalse(JarvisHudFloatingLayoutHelper.shouldUseFullScreenFlags(JarvisHudDisplayMode.CORNER_HUD))
        assertFalse(JarvisHudFloatingLayoutHelper.shouldUseFullScreenFlags(JarvisHudDisplayMode.HOLOGRAPHIC_PANEL))
        assertFalse(JarvisHudFloatingLayoutHelper.shouldUseFullScreenFlags(JarvisHudDisplayMode.DYNAMIC_CAPSULE))
        assertTrue(JarvisHudFloatingLayoutHelper.shouldUseFullScreenFlags(JarvisHudDisplayMode.FULL_SCREEN_JARVIS))

        val sWidth = JarvisHudFloatingLayoutHelper.computeFloatingWidthPx(1080, JarvisHudCardSize.SMALL, maxWidthPx = 1200)
        val mWidth = JarvisHudFloatingLayoutHelper.computeFloatingWidthPx(1080, JarvisHudCardSize.MEDIUM, maxWidthPx = 1200)
        val lWidth = JarvisHudFloatingLayoutHelper.computeFloatingWidthPx(1080, JarvisHudCardSize.LARGE, maxWidthPx = 1200)
        assertTrue(sWidth < mWidth && mWidth < lWidth && lWidth <= 1080)

        val (cx, cy) = JarvisHudFloatingLayoutHelper.clampWindowPosition(
            x = -200,
            y = 5000,
            viewWidthPx = 900,
            viewHeightPx = 400,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            marginPx = 16,
            topInsetPx = 60
        )
        assertEquals(16, cx)
        assertEquals(1984, cy)
    }

    @Test
    fun dedupeHttpsImageUrls_filtersInvalidAndCapsAtEight() {
        val candidates = listOf(
            "http://insecure.example.com/a.jpg",
            "https://example.com/icon.svg",
            "https://example.com/tracking_1x1.png",
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Banana.jpg/400px-Banana.jpg",
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Banana.jpg/800px-Banana.jpg",
            "https://example.com/photo2.jpg",
            "https://example.com/photo2.jpg?size=lg",
            "https://example.com/photo3.webp",
            "https://example.com/photo4.png",
            "https://example.com/photo5.jpg",
            "https://example.com/photo6.jpg",
            "https://example.com/photo7.jpg",
            "https://example.com/photo8.jpg",
            "https://example.com/photo9.jpg",
            "https://commons.wikimedia.org/wiki/commons-logo.png"
        )
        val out = JarvisHudLiveDataEngine.dedupeHttpsImageUrls(candidates)
        assertEquals(8, out.size)
        assertTrue(out.all { it.startsWith("https://") })
        assertTrue(out.none { it.endsWith(".svg") || it.contains("1x1") || it.contains("commons-logo") })
        assertEquals(1, out.count { it.contains("Banana.jpg") })
    }

    @Test
    fun extractWikimediaCommonsImages_filtersMimeAndMinDimensions() {
        val payload = """
            {
              "query": {
                "pages": {
                  "1": {
                    "index": 1,
                    "imageinfo": [{
                      "mime": "image/svg+xml",
                      "width": 800,
                      "height": 800,
                      "url": "https://upload.wikimedia.org/logo.svg",
                      "descriptionurl": "https://commons.wikimedia.org/wiki/File:Logo.svg"
                    }]
                  },
                  "2": {
                    "index": 2,
                    "imageinfo": [{
                      "mime": "image/png",
                      "width": 64,
                      "height": 64,
                      "url": "https://upload.wikimedia.org/tiny.png",
                      "descriptionurl": "https://commons.wikimedia.org/wiki/File:Tiny.png"
                    }]
                  },
                  "3": {
                    "index": 3,
                    "imageinfo": [{
                      "mime": "image/jpeg",
                      "width": 1200,
                      "height": 900,
                      "thumburl": "https://upload.wikimedia.org/thumb_real_1.jpg",
                      "url": "https://upload.wikimedia.org/real_1.jpg",
                      "descriptionurl": "https://commons.wikimedia.org/wiki/File:Real1.jpg"
                    }]
                  }
                }
              }
            }
        """.trimIndent()
        val pairs = JarvisHudLiveDataEngine.extractWikimediaCommonsImages(payload, query = "Real")
        assertEquals(1, pairs.size)
        assertEquals("https://upload.wikimedia.org/thumb_real_1.jpg", pairs[0].first)
        assertEquals("https://commons.wikimedia.org/wiki/File:Real1.jpg", pairs[0].second)
    }

    @Test
    fun dotIndicatorCount_hidesForZeroOrOneAndCapsAtEight() {
        assertEquals(0, JarvisHudFloatingLayoutHelper.dotIndicatorCount(0))
        assertEquals(0, JarvisHudFloatingLayoutHelper.dotIndicatorCount(1))
        assertEquals(2, JarvisHudFloatingLayoutHelper.dotIndicatorCount(2))
        assertEquals(5, JarvisHudFloatingLayoutHelper.dotIndicatorCount(5))
        assertEquals(8, JarvisHudFloatingLayoutHelper.dotIndicatorCount(8))
        assertEquals(8, JarvisHudFloatingLayoutHelper.dotIndicatorCount(14))
    }

    @Test
    fun ghostPassThrough_twoLayerStateAndVoiceUnlock() {
        val locked = JarvisHudFloatingLayoutHelper.resolveGhostState(ghostEnabled = true)
        assertTrue(locked.isGhostEnabled)
        assertFalse(locked.mainCardTouchable)
        assertTrue(locked.unlockPillVisible)
        assertTrue(locked.unlockPillTouchable)

        val unlocked = JarvisHudFloatingLayoutHelper.resolveGhostState(ghostEnabled = false)
        assertFalse(unlocked.isGhostEnabled)
        assertTrue(unlocked.mainCardTouchable)
        assertFalse(unlocked.unlockPillVisible)
        assertFalse(unlocked.unlockPillTouchable)

        assertTrue(JarvisHudFloatingLayoutHelper.isGhostUnlockVoiceCommand("Hey Venom ghost off"))
        assertTrue(JarvisHudFloatingLayoutHelper.isGhostUnlockVoiceCommand("HUD unlock please"))
        assertTrue(JarvisHudFloatingLayoutHelper.isGhostUnlockVoiceCommand("unlock overlay"))
        assertFalse(JarvisHudFloatingLayoutHelper.isGhostUnlockVoiceCommand("open youtube"))
    }

    @Test
    fun sourceChipDeduplication_collapsesDuplicateDomainsToOne() {
        val chips = JarvisHudFloatingLayoutHelper.dedupeSourceChips(
            listOf(
                SearchSourceLink("en.wikipedia.org", "https://en.wikipedia.org/wiki/Narendra_Modi"),
                SearchSourceLink("en.wikipedia.org", "https://en.wikipedia.org/wiki/Prime_Minister_of_India"),
                SearchSourceLink("Reuters", "https://www.reuters.com/world/india/news"),
                SearchSourceLink("Vertex", "https://vertexaisearch.cloud.google.com/redirect"),
                SearchSourceLink("BBC", "https://bbc.com/news/india"),
                SearchSourceLink("Extra", "https://apnews.com/india")
            )
        )
        assertEquals(3, chips.size)
        assertEquals(listOf("en.wikipedia.org", "reuters.com", "bbc.com"), chips.map { it.title })
    }

    @Test
    fun rankAndFilterGalleryImages_locksLeadImageAndFiltersUnrelated() {
        val ranked = JarvisHudLiveDataEngine.rankAndFilterGalleryImages(
            leadPair = "https://upload.wikimedia.org/modi_official.jpg" to "https://en.wikipedia.org/wiki/Narendra_Modi",
            extraCandidates = listOf(
                Triple("https://upload.wikimedia.org/unrelated_sketch.jpg", "https://commons.wikimedia.org/wiki/File:Old_woman.jpg", "Old woman sketch portrait"),
                Triple("https://upload.wikimedia.org/modi_sketch.jpg", "https://commons.wikimedia.org/wiki/File:Modi_sketch.jpg", "Narendra Modi sketch"),
                Triple("https://upload.wikimedia.org/modi_flag_of_india.png", "https://commons.wikimedia.org/wiki/File:Flag_of_India.png", "Narendra Modi Flag_of_India"),
                Triple("https://upload.wikimedia.org/modi_summit.jpg", "https://commons.wikimedia.org/wiki/File:Narendra_Modi_summit.jpg", "Narendra Modi at summit"),
                Triple("https://upload.wikimedia.org/modi_official.jpg?width=640", "https://en.wikipedia.org/wiki/Narendra_Modi", "Narendra Modi duplicate"),
                Triple("https://upload.wikimedia.org/narendra_logo.png", "https://commons.wikimedia.org/wiki/File:Logo.png", "Narendra Modi logo")
            ),
            query = "Narendra Modi",
            maxCount = 8
        )
        assertEquals(2, ranked.size)
        assertEquals("https://upload.wikimedia.org/modi_official.jpg", ranked[0].first)
        assertEquals("https://upload.wikimedia.org/modi_summit.jpg", ranked[1].first)
    }

    @Test
    fun floatingGlassOpacityFloor_andOpaqueImageBacking() {
        assertTrue(JarvisHudFloatingLayoutHelper.effectiveFloatingGlassOpacity(0.20f) >= 0.88f)
        assertTrue(JarvisHudFloatingLayoutHelper.effectiveFloatingGlassOpacity(0.99f) <= 0.96f)
        // Alpha byte of IMAGE_STAGE_OPAQUE_HEX must be 0xFF (100% opaque)
        assertEquals(0xFFL, (JarvisHudFloatingLayoutHelper.IMAGE_STAGE_OPAQUE_HEX ushr 24) and 0xFFL)
    }
}
