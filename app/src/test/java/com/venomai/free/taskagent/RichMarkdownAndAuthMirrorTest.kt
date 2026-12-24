package com.venomai.free.taskagent

import com.venomai.free.ui.components.RichMdBlock
import com.venomai.free.ui.components.cleanShortAgyModelBadge
import com.venomai.free.ui.components.extractWebSourceCitations
import com.venomai.free.ui.components.parseRichMarkdownBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RichMarkdownAndAuthMirrorTest {

    @Test
    fun cleanShortAgyModelBadge_stripsAntigravityPrefixWithoutTruncation() {
        assertEquals("helium-high", cleanShortAgyModelBadge("Antigravity CLI • gemini-helium-high"))
        assertEquals("hydrogen-high", cleanShortAgyModelBadge("Antigravity CLI • models/gemini-hydrogen-high"))
        assertEquals("claude-sonnet-4-6", cleanShortAgyModelBadge("Antigravity CLI • claude-sonnet-4-6"))
        assertEquals("auto", cleanShortAgyModelBadge(""))
    }

    @Test
    fun parseRichMarkdownBlocks_parsesHeadingsDividersListsQuotesTablesAndCode() {
        val sample = """
            ## Summary
            ---
            > Important note
            - First point
            - Second point

            1. **Step One**
            Details about `code`

            | Name | Score |
            | --- | --- |
            | Alpha | 99 |

            ```kotlin
            fun hi() = 1
            ```
        """.trimIndent()

        val blocks = parseRichMarkdownBlocks(sample)
        assertTrue(blocks.any { it is RichMdBlock.Heading && it.level == 2 })
        assertTrue(blocks.any { it is RichMdBlock.Divider })
        assertTrue(blocks.any { it is RichMdBlock.BlockQuote })
        assertTrue(blocks.any { it is RichMdBlock.BulletList && it.items.size == 2 })
        assertTrue(blocks.any { it is RichMdBlock.NumberedItem && it.number == 1 })
        assertTrue(blocks.any { it is RichMdBlock.Table && it.headers == listOf("Name", "Score") })
        assertTrue(blocks.any { it is RichMdBlock.Code && it.language == "kotlin" })
    }

    @Test
    fun extractWebSourceCitations_supportsJsonAndFallbackDomains() {
        val text = "Read more at [PM India](https://www.pmindia.gov.in/en/) and also britannica.com, wikipedia.org (ignore MainActivity.kt)."
        val existing = listOf(AgySourceCitation(1, "Official Docs", "https://example.org/docs"))
        val withWeb = extractWebSourceCitations(text, existing, webSearchEnabled = true)
        assertTrue(withWeb.any { it.url == "https://example.org/docs" })
        assertTrue(withWeb.any { it.url.contains("pmindia.gov.in") })
        assertTrue(withWeb.any { it.siteName.contains("britannica.com") })
        assertTrue(withWeb.any { it.siteName.contains("wikipedia.org") })
        assertTrue(withWeb.none { it.siteName.contains("mainactivity.kt") })

        val withoutWeb = extractWebSourceCitations(text, emptyList(), webSearchEnabled = false)
        assertTrue(withoutWeb.any { it.url.contains("pmindia.gov.in") })
        assertTrue(withoutWeb.none { it.siteName.contains("britannica.com") })
    }
}
