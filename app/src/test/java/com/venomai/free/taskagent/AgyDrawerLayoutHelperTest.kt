package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyDrawerLayoutHelperTest {

    @Test
    fun responsiveDrawerWidthHandlesSmallPhonesNormalPhonesAndTablets() {
        assertEquals(270f, AgyDrawerLayoutHelper.computeDrawerWidthDp(300), 0.1f)
        assertEquals(309.6f, AgyDrawerLayoutHelper.computeDrawerWidthDp(360), 0.1f)
        assertEquals(368f, AgyDrawerLayoutHelper.computeDrawerWidthDp(520), 0.1f)
        assertEquals(400f, AgyDrawerLayoutHelper.computeDrawerWidthDp(840), 0.1f)
    }

    @Test
    fun topInsetUsesLargestRealSourceWhenDialogReturnsZero() {
        // Simulates OEM Dialog returning 0dp while Activity root reports 32dp status bar
        val top = AgyDrawerLayoutHelper.computeEffectiveTopInsetDp(
            composeStatusTopDp = 0f,
            composeCutoutTopDp = 0f,
            compatRootTopDp = 32f
        )
        assertEquals(32f, top, 0.01f)
    }

    @Test
    fun bottomInsetProtectsFooterAgainstNavBarGesturesAndKeyboard() {
        // 3-button nav bar reported only on Activity root while Dialog reports 0dp
        assertEquals(
            48f,
            AgyDrawerLayoutHelper.computeEffectiveBottomInsetDp(
                composeNavBottomDp = 0f,
                composeTappableBottomDp = 0f,
                compatNavBottomDp = 48f,
                compatGestureBottomDp = 24f,
                imeBottomDp = 0f
            ),
            0.01f
        )
        // Gesture-bar fallback when nav bar is 0dp
        assertEquals(
            24f,
            AgyDrawerLayoutHelper.computeEffectiveBottomInsetDp(
                composeNavBottomDp = 0f,
                composeTappableBottomDp = 0f,
                compatNavBottomDp = 0f,
                compatGestureBottomDp = 24f,
                imeBottomDp = 0f
            ),
            0.01f
        )
        // Keyboard open while searching inside drawer -> footer lifts above keyboard
        assertEquals(
            290f,
            AgyDrawerLayoutHelper.computeEffectiveBottomInsetDp(
                composeNavBottomDp = 24f,
                composeTappableBottomDp = 0f,
                compatNavBottomDp = 48f,
                compatGestureBottomDp = 24f,
                imeBottomDp = 290f
            ),
            0.01f
        )
    }

    @Test
    fun scrollableBodyHeightBudgetNeverGoesNegativeOnShortScreens() {
        val budget = AgyDrawerLayoutHelper.computeDrawerContentHeightBudgetDp(
            screenHeightDp = 640f,
            topInsetDp = 28f,
            bottomInsetDp = 48f,
            headerHeightDp = 60f,
            footerHeightDp = 64f
        )
        assertTrue(budget > 400f)

        val cramped = AgyDrawerLayoutHelper.computeDrawerContentHeightBudgetDp(
            screenHeightDp = 320f,
            topInsetDp = 28f,
            bottomInsetDp = 280f,
            headerHeightDp = 60f,
            footerHeightDp = 64f
        )
        assertEquals(0f, cramped, 0.01f)
    }
}
