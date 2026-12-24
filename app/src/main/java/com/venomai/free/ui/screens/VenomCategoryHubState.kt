package com.venomai.free.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Pure-Kotlin policy deciding whether returning to a Category Hub should
 * smoothly glide back to the top (only when scrolled past ~1 screen / bottom half).
 */
object SmoothReturnScrollPolicy {
    const val DURATION_MS: Int = 750
    const val MIN_SCROLL_PX: Int = 300
    const val MIN_SCROLL_FRACTION: Float = 0.45f

    fun shouldAutoScrollToTop(currentScrollPx: Int, maxScrollPx: Int): Boolean {
        if (currentScrollPx < MIN_SCROLL_PX) return false
        if (maxScrollPx <= 0) return false
        return currentScrollPx >= (maxScrollPx * MIN_SCROLL_FRACTION).toInt()
    }
}

/**
 * Session-level category state so MenuHubScreen & SettingsScreen return
 * to the EXACT active category after closing a nested module screen,
 * trigger smooth auto-scroll-to-top on deep return, and reset cleanly on exit.
 */
object VenomCategoryHubState {
    var menuCategoryId by mutableStateOf<String?>(null)
    var settingsCategoryId by mutableStateOf<String?>(null)
    var pendingMenuSmoothTop by mutableStateOf(false)
    var pendingSettingsSmoothTop by mutableStateOf(false)

    fun returnToMenuHub() {
        pendingMenuSmoothTop = true
        menuCategoryId = null
    }

    fun returnToSettingsHub() {
        pendingSettingsSmoothTop = true
        settingsCategoryId = null
    }

    fun resetAll() {
        menuCategoryId = null
        settingsCategoryId = null
        pendingMenuSmoothTop = false
        pendingSettingsSmoothTop = false
    }
}
