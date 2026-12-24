package com.venomai.free.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Session-level category state so MenuHubScreen & SettingsScreen return
 * to the EXACT active category after closing a nested module screen.
 */
object VenomCategoryHubState {
    var menuCategoryId by mutableStateOf<String?>(null)
    var settingsCategoryId by mutableStateOf<String?>(null)

    fun resetAll() {
        menuCategoryId = null
        settingsCategoryId = null
    }
}
