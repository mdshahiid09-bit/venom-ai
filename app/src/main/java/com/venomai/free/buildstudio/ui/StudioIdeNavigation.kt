package com.venomai.free.buildstudio.ui

/**
 * All 10 dedicated top-level screens in the Build Studio AI Coding IDE.
 */
enum class StudioIdeRoute(val label: String, val shortLabel: String, val iconGlyph: String) {
    HOME("Workspace", "Home", "⌂"),
    CHAT("AI Chat", "Chat", "✦"),
    PROJECTS("Projects", "Projects", "▤"),
    EXPLORER("File Explorer", "Files", "◫"),
    EDITOR("Code Editor", "Code", "⟨/⟩"),
    TERMINAL("Terminal", "Term", ">_"),
    PREVIEW("Live Preview", "Preview", "▶"),
    ACTIVITY("Agent Activity", "Activity", "◎"),
    HISTORY("Chat History", "History", "◷"),
    SETTINGS("Settings", "Settings", "⚙")
}

/**
 * Nested sub-screens inside Build Studio Settings (all properly tracked on the Back stack).
 */
enum class StudioSettingsSubScreen(val title: String, val subtitle: String) {
    ROOT("IDE Settings", "Configure Build Studio workspace"),
    APPEARANCE("Appearance & Themes", "Dark/light mode and Venom UI theme sync"),
    AI_PROVIDERS("AI Providers & API Keys", "Gemini, OpenRouter, Groq, NVIDIA & Custom"),
    MODELS("Model Selection", "Default coding models for Web & Android"),
    WORKSPACE("Workspace Configuration", "Auto-verify, checkpoints, autosave & ZIP export"),
    TERMINAL("Terminal Configuration", "Shell binary, timeouts & workspace sync"),
    PREVIEW("Preview Settings", "Localhost server, auto-run & viewport defaults"),
    STORAGE_BACKUP("Storage & Backup", "Encrypted snapshots & local disk usage"),
    NOTIFICATIONS("Notifications", "Build completion & agent alerts"),
    PERMISSIONS("Permissions", "Storage, network & localhost access"),
    ABOUT("About Build Studio", "Version, architecture & engine details")
}

/**
 * Centralized, immutable, unit-testable Back Navigation & Modal State Machine for Build Studio.
 *
 * Enforces the strict 8-tier Android Back priority:
 * 1. Open dialog / popup -> close dialog
 * 2. Open bottom sheet / inline search overlay -> dismiss sheet
 * 3. Navigation drawer open -> close drawer
 * 4. Nested Settings sub-screen -> return to Settings ROOT
 * 5. Project detail sub-screen -> return to Projects list
 * 6. Code Editor open file tab history -> navigate back through editor tab stack
 * 7. Secondary IDE screen -> pop routeStack to previous IDE screen
 * 8. Root screen (HOME) -> open controlled Exit Confirmation dialog instead of closing unexpectedly
 */
data class StudioBackStackState(
    val routeStack: List<StudioIdeRoute> = listOf(StudioIdeRoute.HOME),
    val settingsSubScreen: StudioSettingsSubScreen = StudioSettingsSubScreen.ROOT,
    val selectedProjectDetailId: String? = null,
    val editorTabStack: List<String> = emptyList(),
    val activeDialog: String? = null,
    val activeBottomSheet: String? = null,
    val isDrawerOpen: Boolean = false,
    val showExitConfirmDialog: Boolean = false
) {
    val currentRoute: StudioIdeRoute
        get() = routeStack.lastOrNull() ?: StudioIdeRoute.HOME

    val activeEditorFile: String?
        get() = editorTabStack.lastOrNull()

    fun navigateTo(route: StudioIdeRoute): StudioBackStackState {
        if (currentRoute == route) {
            return copy(
                isDrawerOpen = false,
                settingsSubScreen = if (route == StudioIdeRoute.SETTINGS) StudioSettingsSubScreen.ROOT else settingsSubScreen
            )
        }
        // Prevent duplicate destinations by hoisting existing entry to top of stack
        val deduplicated = routeStack.filterNot { it == route } + route
        return copy(
            routeStack = deduplicated,
            isDrawerOpen = false,
            activeBottomSheet = null,
            selectedProjectDetailId = if (route != StudioIdeRoute.PROJECTS) null else selectedProjectDetailId,
            settingsSubScreen = if (route == StudioIdeRoute.SETTINGS) StudioSettingsSubScreen.ROOT else settingsSubScreen
        )
    }

    fun openSettingsSubScreen(sub: StudioSettingsSubScreen): StudioBackStackState {
        return navigateTo(StudioIdeRoute.SETTINGS).copy(settingsSubScreen = sub)
    }

    fun openProjectDetail(projectId: String): StudioBackStackState {
        return navigateTo(StudioIdeRoute.PROJECTS).copy(selectedProjectDetailId = projectId)
    }

    fun openFileInEditor(path: String): StudioBackStackState {
        val updatedTabs = editorTabStack.filterNot { it == path } + path
        return navigateTo(StudioIdeRoute.EDITOR).copy(editorTabStack = updatedTabs)
    }

    fun closeEditorTab(path: String): StudioBackStackState {
        return copy(editorTabStack = editorTabStack.filterNot { it == path })
    }

    /**
     * Executes the exact 8-tier Back press resolution.
     */
    fun handleBackPress(): StudioBackStackState {
        // 1. Close exit confirm or any open dialog first
        if (showExitConfirmDialog) {
            return copy(showExitConfirmDialog = false)
        }
        if (activeDialog != null) {
            return copy(activeDialog = null)
        }
        // 2. Dismiss bottom sheet first
        if (activeBottomSheet != null) {
            return copy(activeBottomSheet = null)
        }
        // 3. Close navigation drawer first
        if (isDrawerOpen) {
            return copy(isDrawerOpen = false)
        }
        // 4. Nested settings screen -> parent Settings root
        if (currentRoute == StudioIdeRoute.SETTINGS && settingsSubScreen != StudioSettingsSubScreen.ROOT) {
            return copy(settingsSubScreen = StudioSettingsSubScreen.ROOT)
        }
        // 5. Project detail sub-screen -> Projects screen
        if (currentRoute == StudioIdeRoute.PROJECTS && selectedProjectDetailId != null) {
            return copy(selectedProjectDetailId = null)
        }
        // 6. Code Editor open tabs stack -> navigate back to previous open file tab
        if (currentRoute == StudioIdeRoute.EDITOR && editorTabStack.size > 1) {
            return copy(editorTabStack = editorTabStack.dropLast(1))
        }
        // 7. Secondary workspace screen -> pop to previous screen
        if (routeStack.size > 1) {
            return copy(
                routeStack = routeStack.dropLast(1),
                settingsSubScreen = StudioSettingsSubScreen.ROOT,
                selectedProjectDetailId = null
            )
        }
        // 8. Root screen (HOME) -> controlled exit confirmation dialog
        return copy(showExitConfirmDialog = true)
    }
}
