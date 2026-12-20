package com.venomai.free.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomKeyboardPrettyFormatterTest {

    @Test
    fun `beautifyStructuredText removes ugly markdown and fixes staircase indents`() {
        val messy = """
            # Master Prompt: Notes App
            ## 1. Project Overview
              - Develop a comprehensive **Notes App**
                - **CRUD:** Create, read, update, delete
            ### Workflow 1: Linting
                - Run `ESLint` and **Prettier**
        """.trimIndent()

        val pretty = VenomKeyboardBridge.sanitizeKeyboardPayload(messy)
        assertFalse("No raw ** should remain", pretty.contains("**"))
        assertFalse("No raw ## should remain", pretty.contains("##"))
        assertFalse("No raw ### should remain", pretty.contains("###"))
        assertFalse("No raw backticks should remain", pretty.contains("`"))
        assertTrue(pretty.contains("MASTER PROMPT: NOTES APP"))
        assertTrue(pretty.contains("━━━━━━━━━━━━━━━━━━━━━━━━━━"))
        assertTrue(pretty.contains("▸ 1. PROJECT OVERVIEW"))
        assertTrue(pretty.contains("• CRUD: Create, read, update, delete"))
        // Ensure flush-left bullets (no leading space before •)
        pretty.lineSequence().filter { it.contains("•") }.forEach { line ->
            assertFalse("Bullet must not have leading indent: '$line'", line.startsWith(" "))
        }
    }

    @Test
    fun `beautifyStructuredText keeps last complete copy when AI restarts mid-line`() {
        val duplicated = """
            # Master Prompt: Notes App (CI/CD Pipeline)
            ## 1. Project Overview
            - Old partial draft that got interrupted# Master Prompt: Notes App (CI/CD Pipeline)
            ## 1. Project Overview
            - Clean complete Notes App with offline sync, search, and GitHub Actions CI/CD release pipeline.
            ## 2. Security
            - Encrypted local storage and Dependabot scanning.
        """.trimIndent()

        val pretty = VenomKeyboardBridge.sanitizeKeyboardPayload(duplicated)
        assertEquals(
            1,
            Regex("MASTER PROMPT: NOTES APP").findAll(pretty).count()
        )
        assertFalse(pretty.contains("Old partial draft"))
        assertTrue(pretty.contains("▸ 2. SECURITY"))
    }

    @Test
    fun `casual single-line message passes through unchanged`() {
        val msg = "Bhai 10 minute mein call karta hoon!"
        assertEquals(msg, VenomKeyboardBridge.sanitizeKeyboardPayload(msg))
    }
}
