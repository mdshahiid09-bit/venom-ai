package com.venomai.free.shortcuts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutsCatalogTest {

    @Test
    fun startsWithFourMinimalDefaultShortcuts() {
        assertEquals(4, ShortcutsCatalog.DEFAULT_SHORTCUTS.size)
        assertEquals(
            listOf("voice_studio", "girlfriend_mode", "venom_lab", "venom_notes"),
            ShortcutsCatalog.DEFAULT_SHORTCUTS.map { it.targetKey }
        )
    }

    @Test
    fun addsDeduplicatesEditsReordersAndRemovesShortcuts() {
        var items = ShortcutsCatalog.DEFAULT_SHORTCUTS
        // Duplicate section key should be ignored
        items = ShortcutsCatalog.addShortcut(
            items,
            ShortcutItem("dup", "Voice", "Sub", ShortcutKind.APP_SECTION, "voice_studio", ShortcutIconKey.MIC)
        )
        assertEquals(4, items.size)

        // Add custom voice command
        val cmd = ShortcutItem(
            id = "cmd_1",
            label = "Morning Briefing",
            subtitle = "Aaj ka mausam batao",
            kind = ShortcutKind.VOICE_COMMAND,
            targetKey = "Aaj ka mausam batao",
            iconKey = ShortcutIconKey.MIC
        )
        items = ShortcutsCatalog.addShortcut(items, cmd)
        assertEquals(5, items.size)

        // Move up
        items = ShortcutsCatalog.moveShortcut(items, "cmd_1", -1)
        assertEquals("cmd_1", items[3].id)

        // Update label
        items = ShortcutsCatalog.updateShortcut(items, cmd.copy(label = "Weather Check"))
        assertEquals("Weather Check", items.first { it.id == "cmd_1" }.label)

        // Remove
        items = ShortcutsCatalog.removeShortcut(items, "cmd_1")
        assertEquals(4, items.size)
    }

    @Test
    fun roundTripsJsonAndFallsBackSafelyOnCorruptedInput() {
        val custom = ShortcutsCatalog.addShortcut(
            ShortcutsCatalog.DEFAULT_SHORTCUTS,
            ShortcutItem("c1", "Torch On", "Turn on flashlight", ShortcutKind.VOICE_COMMAND, "Turn on flashlight", ShortcutIconKey.BOLT)
        )
        val raw = ShortcutsCatalog.serializeJson(custom)
        val restored = ShortcutsCatalog.deserializeJson(raw)
        assertEquals(custom, restored)

        assertEquals(ShortcutsCatalog.DEFAULT_SHORTCUTS, ShortcutsCatalog.deserializeJson(""))
        assertEquals(ShortcutsCatalog.DEFAULT_SHORTCUTS, ShortcutsCatalog.deserializeJson("{bad json"))
    }

    @Test
    fun filtersSectionsAndPinnedShortcutsCleanly() {
        val thermalMatches = ShortcutsCatalog.filterSectionTargets("thermal")
        assertTrue(thermalMatches.any { it.key == "thermal_cooling" })
        assertNotNull(ShortcutsCatalog.findSectionTarget("jarvis_hud"))
        assertTrue(ShortcutsCatalog.ALL_SECTION_TARGETS.size >= 30)
    }
}
