package com.venomai.free.buildstudio

import com.venomai.free.buildstudio.chat.WorkspacePatchAndCommandEngine
import com.venomai.free.buildstudio.ui.StudioBackStackState
import com.venomai.free.buildstudio.ui.StudioIdeRoute
import com.venomai.free.buildstudio.ui.StudioSettingsSubScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory

class StudioIdeNavigationAndTerminalTest {

    @Test
    fun backPressFollowsStrictEightTierPriorityAndNeverExitsUnexpectedly() {
        var state = StudioBackStackState()
            .navigateTo(StudioIdeRoute.PROJECTS)
            .openProjectDetail("proj-1")
            .openFileInEditor("index.html")
            .openFileInEditor("src/App.jsx")
            .openSettingsSubScreen(StudioSettingsSubScreen.TERMINAL)
            .copy(
                isDrawerOpen = true,
                activeBottomSheet = "search_sheet",
                activeDialog = "rename_dialog"
            )

        // Tier 1: Close dialog first
        state = state.handleBackPress()
        assertNull(state.activeDialog)
        assertEquals("search_sheet", state.activeBottomSheet)

        // Tier 2: Dismiss bottom sheet
        state = state.handleBackPress()
        assertNull(state.activeBottomSheet)
        assertTrue(state.isDrawerOpen)

        // Tier 3: Close navigation drawer
        state = state.handleBackPress()
        assertFalse(state.isDrawerOpen)
        assertEquals(StudioSettingsSubScreen.TERMINAL, state.settingsSubScreen)

        // Tier 4: Nested Settings sub-screen -> Settings ROOT
        state = state.handleBackPress()
        assertEquals(StudioIdeRoute.SETTINGS, state.currentRoute)
        assertEquals(StudioSettingsSubScreen.ROOT, state.settingsSubScreen)

        // Tier 7: Pop SETTINGS -> back to EDITOR
        state = state.handleBackPress()
        assertEquals(StudioIdeRoute.EDITOR, state.currentRoute)
        assertEquals("src/App.jsx", state.activeEditorFile)

        // Tier 6: Code Editor tab history -> previous open tab (index.html)
        state = state.handleBackPress()
        assertEquals(StudioIdeRoute.EDITOR, state.currentRoute)
        assertEquals("index.html", state.activeEditorFile)

        // Tier 7: Pop EDITOR -> PROJECTS -> HOME
        state = state.handleBackPress()
        assertEquals(StudioIdeRoute.PROJECTS, state.currentRoute)
        state = state.handleBackPress()
        assertEquals(StudioIdeRoute.HOME, state.currentRoute)
        assertFalse(state.showExitConfirmDialog)

        // Tier 8: At ROOT (HOME) -> show controlled exit confirmation dialog instead of closing immediately
        state = state.handleBackPress()
        assertTrue(state.showExitConfirmDialog)

        // Pressing Back again dismisses exit confirmation safely
        state = state.handleBackPress()
        assertFalse(state.showExitConfirmDialog)
        assertEquals(StudioIdeRoute.HOME, state.currentRoute)
    }

    @Test
    fun navigationDeduplicatesRepeatedDestinations() {
        val state = StudioBackStackState()
            .navigateTo(StudioIdeRoute.CHAT)
            .navigateTo(StudioIdeRoute.TERMINAL)
            .navigateTo(StudioIdeRoute.CHAT)

        assertEquals(listOf(StudioIdeRoute.HOME, StudioIdeRoute.TERMINAL, StudioIdeRoute.CHAT), state.routeStack)
    }

    @Test
    fun workspaceTerminalExecutesRealFileOperations() {
        val dir = createTempDirectory("venom_ide_term_test").toFile()
        try {
            val touchRes = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(dir, "touch src/App.jsx")
            assertEquals(0, touchRes.exitCode)
            assertTrue(dir.resolve("src/App.jsx").exists())

            val mvRes = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(dir, "mv src/App.jsx src/Main.jsx")
            assertEquals(0, mvRes.exitCode)
            assertFalse(dir.resolve("src/App.jsx").exists())
            assertTrue(dir.resolve("src/Main.jsx").exists())

            val treeRes = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(dir, "tree")
            assertEquals(0, treeRes.exitCode)
            assertTrue(treeRes.stdout.contains("Main.jsx"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
