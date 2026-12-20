package com.venomai.free.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomNotesTest {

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
    fun buildMarkdownExportTextAndSafeFileNameWork() {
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

        assertEquals("My_Notes_App.md", VenomNotesRuntime.safeFileName("My Notes: App!", "md"))
        assertEquals("Plan_1.txt", VenomNotesRuntime.safeFileName("Plan 1", ".txt"))
    }

    @Test
    fun noteCategoryAndNormalizedTitleWork() {
        val blank = VenomNoteItem(id = "1", title = "   ", content = "Hello")
        assertEquals("Untitled Note", blank.normalizedTitle())
        assertEquals("Prompt", VenomNoteCategory.PROMPT.label)
    }
}
