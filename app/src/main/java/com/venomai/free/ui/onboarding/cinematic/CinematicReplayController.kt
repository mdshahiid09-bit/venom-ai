package com.venomai.free.ui.onboarding.cinematic

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight, zero-risk replay trigger so MenuHubScreen can launch
 * the Cinematic Onboarding Experience again without modifying AppScreen
 * routes or VenomViewModel.
 */
object CinematicReplayController {
    private val _replayRequested = MutableStateFlow(false)
    val replayRequested: StateFlow<Boolean> = _replayRequested.asStateFlow()

    fun triggerReplay() {
        _replayRequested.value = true
    }

    fun dismissReplay() {
        _replayRequested.value = false
    }
}
