package com.venomai.free.brain

import com.venomai.free.cursor.PerceptionElement
import com.venomai.free.cursor.PerceptionElementRole
import com.venomai.free.cursor.ScreenPerceptionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartContextWindowManagerTest {

    @Test
    fun buildPrompt_neverTruncatesProtectedCoreAndRespectsCompactBudget() {
        val core = "PROTECTED_CORE: HONEST_COMMAND_EXECUTION_DIRECTIVE | main kar rahi hoon | live cursor active"
        val manager = SmartContextWindowManager(maxTotalChars = 17_800, maxRecentTurns = 6, maxRecentActions = 4)

        for (i in 1..25) {
            manager.recordTurn("user", "Message number $i " + "x".repeat(120), i.toLong())
        }
        for (i in 1..8) {
            manager.recordVerifiedAction("Action step $i", ok = i % 2 == 0)
        }
        manager.updateLatestScreenSnapshot(
            ScreenPerceptionSnapshot(
                timestampMs = 999L,
                packageName = "com.google.android.youtube",
                screenWidth = 1080,
                screenHeight = 2400,
                elements = listOf(
                    PerceptionElement(
                        id = 1,
                        role = PerceptionElementRole.ICON,
                        label = "search",
                        rawLabel = "Search",
                        centerX = 945,
                        centerY = 135,
                        left = 900,
                        top = 90,
                        right = 990,
                        bottom = 180,
                        rowContext = "",
                        viewIdHint = "menu_item_search",
                        isClickable = true,
                        isEditable = false,
                        isChecked = false,
                        isScrollable = false
                    )
                )
            )
        )

        val payload = manager.buildPrompt(
            protectedCore = core,
            onDemandMemoryHint = "User prefers Hinglish replies."
        )

        assertTrue(payload.protectedCoreIntact)
        assertTrue(payload.fullPrompt.contains("HONEST_COMMAND_EXECUTION_DIRECTIVE"))
        assertTrue(payload.fullPrompt.contains("main kar rahi hoon"))
        assertTrue(payload.totalChars <= 17_800)
        assertEquals(4, payload.retainedActionCount)
        assertEquals(3, payload.summarizedTurnCount)
        assertTrue(payload.retainedTurnCount <= 6)
        assertTrue(payload.fullPrompt.contains("[1] icon \"search\" (945,135)"))
    }

    @Test
    fun updateLatestScreenSnapshot_replacesStaleSnapshotCompletely() {
        val manager = SmartContextWindowManager()
        manager.updateLatestScreenSnapshot(
            ScreenPerceptionSnapshot(10L, "com.old.app", 1080, 2400, emptyList())
        )
        manager.updateLatestScreenSnapshot(
            ScreenPerceptionSnapshot(20L, "com.new.app", 1080, 2400, emptyList())
        )

        val payload = manager.buildPrompt("CORE")
        assertTrue(payload.fullPrompt.contains("com.new.app"))
        assertTrue(!payload.fullPrompt.contains("com.old.app"))
    }
}
