package com.venomai.free.cursor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveScreenPerceptionTest {

    private fun sampleScreen(): ScreenPerceptionSnapshot {
        val engine = LiveScreenPerceptionEngine()
        val nodes = listOf(
            // Invisible node must be skipped
            RawUiNode(text = "Hidden", left = 10, top = 10, right = 100, bottom = 60, isClickable = true, isVisible = false),
            // 0x0 node must be skipped
            RawUiNode(text = "Zero", left = 50, top = 50, right = 50, bottom = 50, isClickable = true, isVisible = true),
            // Unclickable child icon climbs to clickable ancestor within 4 levels
            RawUiNode(
                contentDescription = "Search YouTube",
                viewId = "com.google.android.youtube:id/menu_item_search",
                left = 920, top = 110, right = 970, bottom = 160,
                isClickable = false,
                parentChain = listOf(
                    RawUiNode(left = 910, top = 100, right = 980, bottom = 170, isClickable = false),
                    RawUiNode(left = 900, top = 90, right = 990, bottom = 180, isClickable = true)
                )
            ),
            // Duplicate "More options" dots with row context
            RawUiNode(contentDescription = "More options", left = 960, top = 400, right = 1040, bottom = 480, isClickable = true, rowContext = "Kesariya song"),
            RawUiNode(contentDescription = "More options", left = 960, top = 900, right = 1040, bottom = 980, isClickable = true, rowContext = "Pal Pal song"),
            RawUiNode(contentDescription = "More options", left = 960, top = 1400, right = 1040, bottom = 1480, isClickable = true, rowContext = "Tum Hi Ho")
        )
        return engine.indexSnapshot(
            timestampMs = 1_000L,
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            rawNodes = nodes
        )
    }

    @Test
    fun indexSnapshot_filtersInvalidNodesAndClimbsToClickableAncestor() {
        val snap = sampleScreen()
        assertEquals(4, snap.elements.size)
        val search = snap.findById(1)
        assertNotNull(search)
        assertEquals("search", search!!.label)
        assertEquals(945, search.centerX)
        assertEquals(135, search.centerY)
    }

    @Test
    fun resolveTarget_byExactIdReturnsExactCenter() {
        val engine = LiveScreenPerceptionEngine()
        val snap = sampleScreen()
        val result = engine.resolveTarget(snap, targetId = 1)
        assertTrue(result.isExactHit)
        assertEquals(945, result.resolved!!.centerX)
        assertEquals(135, result.resolved!!.centerY)
    }

    @Test
    fun resolveTarget_duplicateDotsWithoutHintReturnsAmbiguous() {
        val engine = LiveScreenPerceptionEngine()
        val snap = sampleScreen()
        val result = engine.resolveTarget(snap, query = "more options")
        assertTrue(result.ambiguous)
        assertNull(result.resolved)
        assertEquals(3, result.candidates.size)
    }

    @Test
    fun resolveTarget_duplicateDotsDisambiguatedByOrdinalAndContext() {
        val engine = LiveScreenPerceptionEngine()
        val snap = sampleScreen()

        val second = engine.resolveTarget(snap, query = "second more options")
        assertTrue(second.isExactHit)
        assertEquals("Pal Pal song", second.resolved!!.rowContext)

        val byContext = engine.resolveTarget(snap, query = "more options Pal Pal song")
        assertTrue(byContext.isExactHit)
        assertEquals("Pal Pal song", byContext.resolved!!.rowContext)
    }

    @Test
    fun verifiedClickEvaluator_neverClaimsFakeSuccess() {
        val cancelled = SkydiveVerifiedClickEvaluator.evaluate(
            gestureOutcome = GestureOutcome.CANCELLED,
            uiChangedAfterGesture = false
        )
        assertFalse(cancelled.ok)
        assertTrue(cancelled.shouldRunActionClickFallback)

        val noDiff = SkydiveVerifiedClickEvaluator.evaluate(
            gestureOutcome = GestureOutcome.COMPLETED,
            uiChangedAfterGesture = false,
            alreadyTriedFallback = true,
            actionClickFallbackSucceeded = true,
            uiChangedAfterFallback = false
        )
        assertFalse(noDiff.ok)
        assertEquals("no_ui_change_verified", noDiff.code)

        val realSuccess = SkydiveVerifiedClickEvaluator.evaluate(
            gestureOutcome = GestureOutcome.COMPLETED,
            uiChangedAfterGesture = true
        )
        assertTrue(realSuccess.ok)
    }

    @Test
    fun skydiveDefaults_matchLockedSpec() {
        val defaults = SkydiveModeSettings()
        assertEquals(SkydiveVisualMode.ACT, defaults.visualMode)
        assertEquals(SkydiveSpeedPreset.FAST, defaults.speedPreset)
        assertTrue(defaults.waitForFullSentence)
        assertTrue(defaults.zeroFrameStorage)
        assertTrue(defaults.wakeWordVisionCursorParity)
        assertTrue(defaults.pureArrowOnly)
    }
}
