package com.venomai.free.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationBackStackTest {

    @Test
    fun multiLevelPushAndPop_returnsExactParentsInReverseOrder() {
        val stack = NavigationBackStack()
        var current: AppScreen = AppScreen.Main

        stack.onNavigate(current, AppScreen.MenuHub)
        current = AppScreen.MenuHub

        stack.onNavigate(current, AppScreen.VenomLabSection)
        current = AppScreen.VenomLabSection

        stack.onNavigate(current, AppScreen.DiagnosticsLabSection)
        current = AppScreen.DiagnosticsLabSection

        current = stack.pop(current)
        assertEquals(AppScreen.VenomLabSection, current)

        current = stack.pop(current)
        assertEquals(AppScreen.MenuHub, current)

        current = stack.pop(current)
        assertEquals(AppScreen.Main, current)

        // Extra pop stays cleanly on Main
        assertEquals(AppScreen.Main, stack.pop(current))
    }

    @Test
    fun navigatingToMainOrClear_resetsStack() {
        val stack = NavigationBackStack()
        stack.onNavigate(AppScreen.Main, AppScreen.SettingsHub)
        stack.onNavigate(AppScreen.SettingsHub, AppScreen.ModelsSection)
        assertEquals(2, stack.size())

        stack.onNavigate(AppScreen.ModelsSection, AppScreen.Main)
        assertEquals(0, stack.size())
        assertEquals(AppScreen.Main, stack.pop(AppScreen.Main))
    }

    @Test
    fun ignoresDuplicateSelfNavigationAndSplash_andCapsDepth() {
        val stack = NavigationBackStack(maxDepth = 3)
        stack.onNavigate(AppScreen.Splash, AppScreen.Main)
        assertEquals(0, stack.size())

        stack.onNavigate(AppScreen.Main, AppScreen.SettingsHub)
        stack.onNavigate(AppScreen.SettingsHub, AppScreen.SettingsHub)
        assertEquals(1, stack.size())

        stack.onNavigate(AppScreen.SettingsHub, AppScreen.ApiKeySection)
        stack.onNavigate(AppScreen.ApiKeySection, AppScreen.ModelsSection)
        stack.onNavigate(AppScreen.ModelsSection, AppScreen.LogsSection)
        assertEquals(3, stack.size())
    }
}
