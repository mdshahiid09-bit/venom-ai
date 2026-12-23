package com.venomai.free.ui.navigation

import com.venomai.free.data.model.AppScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTransitionPolicyTest {

    @Test
    fun `timing constants stay snappy for enterprise navigation`() {
        assertTrue(NavigationTransitionPolicy.SCREEN_TRANSITION_MS in 100..180)
        assertTrue(NavigationTransitionPolicy.TAB_TRANSITION_MS in 80..150)
        assertEquals(6, NavigationTransitionPolicy.SLIDE_OFFSET_DIVISOR)
    }

    @Test
    fun `splash transitions always use clean fade`() {
        assertEquals(
            TransitionDirection.FADE,
            NavigationTransitionPolicy.resolveDirection(AppScreen.Splash, AppScreen.Main)
        )
        assertEquals(
            TransitionDirection.FADE,
            NavigationTransitionPolicy.resolveDirection(AppScreen.Main, AppScreen.Splash)
        )
        assertEquals(
            TransitionDirection.FADE,
            NavigationTransitionPolicy.resolveDirection(AppScreen.Main, AppScreen.Main)
        )
    }

    @Test
    fun `drilling down from Main to Settings to VenomLab to AlarmStudio slides forward`() {
        assertEquals(
            TransitionDirection.FORWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.Main, AppScreen.SettingsHub)
        )
        assertEquals(
            TransitionDirection.FORWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.SettingsHub, AppScreen.VenomLabSection)
        )
        assertEquals(
            TransitionDirection.FORWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.VenomLabSection, AppScreen.VenomAlarmSection)
        )
        assertEquals(
            TransitionDirection.FORWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.Main, AppScreen.ShortcutsHubSection)
        )
    }

    @Test
    fun `returning back from deep studios to hub to Main slides backward`() {
        assertEquals(
            TransitionDirection.BACKWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.VenomAlarmSection, AppScreen.VenomLabSection)
        )
        assertEquals(
            TransitionDirection.BACKWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.VenomLabSection, AppScreen.SettingsHub)
        )
        assertEquals(
            TransitionDirection.BACKWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.SettingsHub, AppScreen.Main)
        )
        assertEquals(
            TransitionDirection.BACKWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.ShortcutsHubSection, AppScreen.Main)
        )
        assertEquals(
            TransitionDirection.BACKWARD,
            NavigationTransitionPolicy.resolveDirection(AppScreen.VenomAlarmSection, AppScreen.Main)
        )
    }
}
