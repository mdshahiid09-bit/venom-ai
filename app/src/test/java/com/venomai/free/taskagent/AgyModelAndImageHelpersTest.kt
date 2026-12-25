package com.venomai.free.taskagent

import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.ui.theme.ThemeContrastAudit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyModelAndImageHelpersTest {

    // -----------------------------------------------------------------------
    // (a) Dynamic model grouping & base-family count
    // -----------------------------------------------------------------------

    @Test
    fun groupRealModelsByBaseCollapsesEffortVariantsIntoBaseRows() {
        val discovered = listOf(
            "gemini-helium-low",
            "gemini-helium-medium",
            "gemini-helium-high",
            "gemini-helium-xhigh",
            "gemini-4-hydrogen-low",
            "gemini-4-hydrogen-medium",
            "gemini-4-hydrogen-high",
            "gemini-4-hydrogen-xhigh"
        )
        val baseRows = AgyModelAndImageHelpers.groupRealModelsByBase(
            discoveredModels = discovered,
            activeModel = "gemini-helium-medium",
            preferredEffort = "medium"
        )
        assertEquals(2, baseRows.size)
        assertEquals("Gemini Helium", baseRows[0].displayName)
        assertEquals("gemini-helium-medium", baseRows[0].representativeModelId)
        assertEquals(listOf("low", "medium", "high", "xhigh"), baseRows[0].supportedEfforts)
        assertEquals("Gemini 4 Hydrogen", baseRows[1].displayName)
        assertEquals("gemini-4-hydrogen-medium", baseRows[1].representativeModelId)
    }

    @Test
    fun groupRealModelsByBaseHandlesArbitraryFutureModelsWithoutHardcoding() {
        val discovered = listOf(
            "claude-opus-4-low",
            "claude-opus-4-high",
            "gemini-5-nova-xhigh",
            "custom-solo-model"
        )
        val baseRows = AgyModelAndImageHelpers.groupRealModelsByBase(
            discoveredModels = discovered,
            activeModel = "",
            preferredEffort = "high"
        )
        assertEquals(3, baseRows.size)
        assertEquals(listOf("claude-opus-4", "gemini-5-nova", "custom-solo-model"), baseRows.map { it.familyKey })
        assertEquals("claude-opus-4-high", baseRows[0].representativeModelId)
    }

    // -----------------------------------------------------------------------
    // (b) Real effort variant selection (xhigh supported, max rejected)
    // -----------------------------------------------------------------------

    @Test
    fun resolveModelVariantForBaseMapsXhighAndRejectsMax() {
        val base = AgyBaseModelOption(
            familyKey = "gemini-helium",
            displayName = "Gemini Helium",
            representativeModelId = "gemini-helium-high",
            variantIds = listOf("gemini-helium-low", "gemini-helium-medium", "gemini-helium-high", "gemini-helium-xhigh"),
            supportedEfforts = listOf("low", "medium", "high", "xhigh")
        )
        assertEquals("gemini-helium-xhigh" to "xhigh", AgyModelAndImageHelpers.resolveModelVariantForBase(base, "xhigh"))
        // Legacy "max" normalizes safely to "high"
        assertEquals("gemini-helium-high" to "high", AgyModelAndImageHelpers.resolveModelVariantForBase(base, "max"))
        assertFalse(AgySelectionAndDedupeHelpers.SUPPORTED_EFFORT_OPTIONS.any { it.id == "max" })
    }

    // -----------------------------------------------------------------------
    // (c) Image-gen placeholder -> completed card transition & real timer
    // -----------------------------------------------------------------------

    @Test
    fun imageCardTransitionsFromGeneratingToCompletedWithoutFakePercent() {
        val startMs = 1_000_000L
        assertEquals(17, AgyModelAndImageHelpers.realElapsedSeconds(startMs, startMs + 17_400L))
        assertEquals(0, AgyModelAndImageHelpers.realElapsedSeconds(0L, startMs))

        val genState = AgyModelAndImageHelpers.resolveImageCardState(
            isRunning = true,
            activeStepLabel = "Generating image via image-generator",
            liveWorkSteps = listOf(LiveWorkStep(icon = "tool", title = "Generating image...")),
            startedAtMs = startMs,
            completedArtifact = null
        )
        assertNotNull(genState)
        assertEquals(AgyImageCardPhase.GENERATING, genState!!.phase)
        assertEquals(startMs, genState.startedAtMs)
        assertEquals("Generating image...", genState.statusLabel)
        assertNull(genState.completedArtifact)

        val imgArtifact = TaskMediaArtifact(
            id = "img-1",
            displayName = "generated.png",
            localPath = "/tmp/generated.png",
            mimeType = "image/png",
            mediaType = TaskMediaType.IMAGE,
            sizeBytes = 4096L
        )
        val doneState = AgyModelAndImageHelpers.resolveImageCardState(
            isRunning = false,
            activeStepLabel = null,
            liveWorkSteps = emptyList(),
            startedAtMs = startMs,
            completedArtifact = imgArtifact
        )
        assertNotNull(doneState)
        assertEquals(AgyImageCardPhase.COMPLETED, doneState!!.phase)
        assertEquals(imgArtifact, doneState.completedArtifact)
    }

    // -----------------------------------------------------------------------
    // (d) Full 12-theme + Default design system WCAG contrast & token audit
    // -----------------------------------------------------------------------

    @Test
    fun allThirteenDesignThemesPassContrastAuditAndHaveDistinctTokens() {
        assertEquals(12, UiDesignTheme.paidThemes.size)
        UiDesignTheme.entries.forEach { theme ->
            val s = theme.spec
            val primaryOnSurface = ThemeContrastAudit.contrastRatio(s.textPrimary, s.surface)
            val primaryOnBg = ThemeContrastAudit.contrastRatio(s.textPrimary, s.bgTop)
            val secondaryOnSurface = ThemeContrastAudit.contrastRatio(s.textSecondary, s.surface)
            val onAccentPrimary = ThemeContrastAudit.contrastRatio(ThemeContrastAudit.bestOnColor(s.accentPrimary), s.accentPrimary)
            val onAccentSecondary = ThemeContrastAudit.contrastRatio(ThemeContrastAudit.bestOnColor(s.accentSecondary), s.accentSecondary)

            assertTrue("${theme.id} textPrimary on surface too low: $primaryOnSurface", primaryOnSurface >= 4.5)
            assertTrue("${theme.id} textPrimary on bgTop too low: $primaryOnBg", primaryOnBg >= 4.5)
            assertTrue("${theme.id} textSecondary on surface too low: $secondaryOnSurface", secondaryOnSurface >= 3.0)
            assertTrue("${theme.id} onAccentPrimary too low: $onAccentPrimary", onAccentPrimary >= 4.5)
            assertTrue("${theme.id} onAccentSecondary too low: $onAccentSecondary", onAccentSecondary >= 4.5)
            assertTrue("${theme.id} borderWidthDp must be positive", s.borderWidthDp > 0f)
            assertTrue("${theme.id} cornerRadiusDp must be positive", s.cornerRadiusDp > 0)
            assertTrue("${theme.id} cardSurfaceAlpha out of range", s.cardSurfaceAlpha in 0.5f..1.0f)
        }
        // Confirm real design system diversity (not color-only swaps)
        val distinctRadii = UiDesignTheme.paidThemes.map { it.spec.cornerRadiusDp }.toSet()
        val distinctBorders = UiDesignTheme.paidThemes.map { it.spec.borderWidthDp }.toSet()
        val distinctElevations = UiDesignTheme.paidThemes.map { it.spec.elevationDp }.toSet()
        assertTrue("Expected diverse corner radii across 12 themes", distinctRadii.size >= 6)
        assertTrue("Expected diverse border widths across 12 themes", distinctBorders.size >= 5)
        assertTrue("Expected diverse elevations across 12 themes", distinctElevations.size >= 5)
    }
}
