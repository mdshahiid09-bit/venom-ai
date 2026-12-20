package com.venomai.free.notes

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomNotesTest {

    @Test
    fun safeFileNameCollapsesSpacesAndSymbols() {
        assertEquals("My_Notes_App.md", VenomNotesRuntime.safeFileName("My Notes: App!", "md"))
        assertEquals("Plan_1.txt", VenomNotesRuntime.safeFileName("Plan 1", ".txt"))
        assertEquals("Invoice_2026.pdf", VenomNotesRuntime.safeFileName("Invoice / 2026?", "pdf"))
    }

    @Test
    fun buildFormattedExportTextCleansMarkdownAndAddsBanner() {
        val messy = """
            ## 1. Overview
            - **Fast** offline notes
            - Clean **Venom Keyboard** typing
        """.trimIndent()
        val out = VenomNotesRuntime.buildFormattedExportText("Notes App Plan", messy)
        assertTrue(out.startsWith("NOTES APP PLAN"))
        assertTrue(out.contains("━━━━━━━━━━━━━━━━━━━━━━━━━━"))
        assertTrue(out.contains("▸ 1. OVERVIEW"))
        assertFalse(out.contains("**"))
        assertFalse(out.contains("##"))
        assertTrue(out.contains("• Fast offline notes"))
    }

    @Test
    fun buildMarkdownExportTextConvertsBackCleanly() {
        val pretty = """
            NOTES APP PLAN
            ━━━━━━━━━━━━━━━━━━━━━━━━━━
            ▸ 1. FEATURES
            • Fast offline notes
        """.trimIndent()
        val md = VenomNotesRuntime.buildMarkdownExportText("Notes App Plan", pretty)
        assertTrue(md.startsWith("# Notes App Plan"))
        assertTrue(md.contains("## 1. FEATURES"))
        assertTrue(md.contains("- Fast offline notes"))
    }

    @Test
    fun v1JsonMigratesSafelyToV2Defaults() {
        val v1Json = """[{"id":"n1","title":"Old Note","content":"Hello V1","category":"NOTE"}]"""
        val parser = Json { ignoreUnknownKeys = true }
        val list = parser.decodeFromString<List<VenomNoteItem>>(v1Json)
        assertEquals(1, list.size)
        assertEquals("Old Note", list[0].normalizedTitle())
        assertFalse(list[0].archived)
        assertFalse(list[0].isLocked)
        assertNull(list[0].trashedAtMs)
        assertEquals(VenomNoteColorTone.DEFAULT, list[0].colorTone)
    }

    @Test
    fun undoRedoHistoryWorksAccurately() {
        val h = NoteUndoHistory(maxEntries = 10)
        assertFalse(h.canUndo())
        h.record("", "Hello")
        h.record("Hello", "Hello World")
        assertTrue(h.canUndo())
        assertEquals("Hello", h.undo("Hello World"))
        assertTrue(h.canRedo())
        assertEquals("Hello World", h.redo("Hello"))
        assertEquals("Hello", h.undo("Hello World"))
        assertEquals("", h.undo("Hello"))
    }

    @Test
    fun checklistStatsAndToggleWork() {
        val body = """
            # Tasks
            - [ ] Buy milk
            - [x] Push PR
        """.trimIndent()
        val item = VenomNoteItem(id = "1", title = "Todo", content = body)
        assertEquals(1 to 2, item.checklistStats())
        val toggled = VenomNotesRuntime.toggleChecklistLine(body, 1)
        assertTrue(toggled.contains("- [x] Buy milk"))
        val untoggled = VenomNotesRuntime.toggleChecklistLine(toggled, 2)
        assertTrue(untoggled.contains("- [ ] Push PR"))
    }

    @Test
    fun autoTitleAndQuickSummaryWork() {
        val body = "## Sprint Plan\n- Ship Notes Studio V2\n- Test Bunty voices offline"
        assertEquals("Sprint Plan", VenomNotesRuntime.autoTitleFromContent(body))
        val summary = VenomNotesRuntime.buildQuickSummary("Sprint", body)
        assertTrue(summary.contains("Summary — Sprint"))
        assertTrue(summary.contains("Ship Notes Studio V2"))
    }
}
