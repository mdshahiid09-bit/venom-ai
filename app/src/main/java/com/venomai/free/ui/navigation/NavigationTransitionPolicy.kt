package com.venomai.free.ui.navigation

import com.venomai.free.data.model.AppScreen

/**
 * Directional screen transition policy for Venom AI's single-activity Compose router.
 * Replaces sluggish 300ms Crossfade with crisp 140ms enterprise-grade directional Slide + Fade.
 */
enum class TransitionDirection {
    FADE,
    FORWARD,
    BACKWARD
}

object NavigationTransitionPolicy {
    const val SCREEN_TRANSITION_MS: Int = 140
    const val TAB_TRANSITION_MS: Int = 120
    const val SLIDE_OFFSET_DIVISOR: Int = 6

    fun screenDepth(screen: AppScreen): Int = when (screen) {
        AppScreen.Splash -> 0
        AppScreen.Main -> 1

        // Level 2: Primary hubs opened directly from Main
        AppScreen.SettingsHub,
        AppScreen.MenuHub,
        AppScreen.ShortcutsHubSection,
        AppScreen.TaskAgentSettingsHub -> 2

        // Level 4: Deep sub-studios opened inside Venom Lab or sub-settings
        AppScreen.VenomKeyboardStudioSection,
        AppScreen.MySkillsSection,
        AppScreen.AdminGitHubOpsSection,
        AppScreen.VenomNotesSection,
        AppScreen.DiagnosticsLabSection,
        AppScreen.VoiceMacrosSection,
        AppScreen.JarvisHudStudioSection,
        AppScreen.VenomAlarmSection,
        AppScreen.UiDesignStudioSection,
        AppScreen.VoiceStudioSection,
        AppScreen.ModeVoicesSection,
        AppScreen.ScreenVisionGlowStudioSection,
        AppScreen.FavoriteContactsSettingsSection,
        AppScreen.CallerIdShieldSection,
        AppScreen.OwnerFaceLockSection,
        AppScreen.InterruptBargeInSection,
        AppScreen.WakeWordDebugSection -> 4

        // Level 3: Venom Lab & all standard feature/settings sections
        else -> 3
    }

    fun resolveDirection(from: AppScreen, to: AppScreen): TransitionDirection {
        if (from == to) return TransitionDirection.FADE
        if (from == AppScreen.Splash || to == AppScreen.Splash) return TransitionDirection.FADE

        val fromDepth = screenDepth(from)
        val toDepth = screenDepth(to)
        return when {
            toDepth > fromDepth -> TransitionDirection.FORWARD
            toDepth < fromDepth -> TransitionDirection.BACKWARD
            else -> TransitionDirection.FORWARD
        }
    }
}
