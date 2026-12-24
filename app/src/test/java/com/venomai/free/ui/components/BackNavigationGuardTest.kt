package com.venomai.free.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackNavigationGuardTest {

    @Test
    fun doubleBackExit_firstPressDoesNotExit() {
        assertFalse(DoubleBackExitPolicy.shouldExit(lastBackPressMs = 0L, nowMs = 10_000L))
    }

    @Test
    fun doubleBackExit_withinTwoSecondsExits() {
        assertTrue(DoubleBackExitPolicy.shouldExit(lastBackPressMs = 10_000L, nowMs = 11_500L))
        assertTrue(DoubleBackExitPolicy.shouldExit(lastBackPressMs = 10_000L, nowMs = 12_000L))
    }

    @Test
    fun doubleBackExit_afterTwoSecondsDoesNotExit() {
        assertFalse(DoubleBackExitPolicy.shouldExit(lastBackPressMs = 10_000L, nowMs = 12_001L))
    }

    @Test
    fun layeredBackResolver_prioritizesOverlayThenUnsavedThenNavigate() {
        assertEquals(
            BackResolutionAction.CLOSE_OVERLAY,
            BackNavigationResolver.resolve(hasOpenOverlay = true, hasUnsavedChanges = true)
        )
        assertEquals(
            BackResolutionAction.CLOSE_OVERLAY,
            BackNavigationResolver.resolve(hasOpenOverlay = true, hasUnsavedChanges = false)
        )
        assertEquals(
            BackResolutionAction.CONFIRM_UNSAVED,
            BackNavigationResolver.resolve(hasOpenOverlay = false, hasUnsavedChanges = true)
        )
        assertEquals(
            BackResolutionAction.NAVIGATE_BACK,
            BackNavigationResolver.resolve(hasOpenOverlay = false, hasUnsavedChanges = false)
        )
    }
}