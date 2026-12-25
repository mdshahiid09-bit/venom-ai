package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyWebsiteBuilderTest {

    @Test
    fun sanitizeProjectSlug_blocksTraversalAndBuildsCleanPath() {
        assertEquals("coffee-shop", AgyWebsiteBuilderEngine.sanitizeProjectSlug("../../coffee/shop website banao"))
        assertEquals("venom-site", AgyWebsiteBuilderEngine.sanitizeProjectSlug("ek website banao"))
        assertEquals("portfolio-app", AgyWebsiteBuilderEngine.sanitizeProjectSlug("Portfolio App!!!"))

        val (path, isEdit) = AgyWebsiteBuilderEngine.resolveWebsiteWorkspaceDir(
            prompt = "Build a modern gym website",
            activeWebsiteProjectDir = null
        )
        assertFalse(isEdit)
        assertTrue(path.startsWith("/storage/emulated/0/VenomProjects/"))
        assertFalse(path.contains(".."))
    }

    @Test
    fun vaguePromptDetection_clarifiesOnlyVagueRequests() {
        assertTrue(AgyWebsiteBuilderEngine.isVagueWebsitePrompt("ek website banao"))
        assertTrue(AgyWebsiteBuilderEngine.isVagueWebsitePrompt("build a website"))
        assertFalse(AgyWebsiteBuilderEngine.isVagueWebsitePrompt("Build a modern coffee shop landing page with menu and dark mode"))
        assertFalse(AgyWebsiteBuilderEngine.isVagueWebsitePrompt("Create a React dashboard for sales analytics"))

        assertEquals(
            WebsiteTechStack.STATIC_HTML,
            AgyWebsiteBuilderEngine.selectTechStack("Build a simple portfolio website")
        )
        assertEquals(
            WebsiteTechStack.REACT_VITE_TAILWIND,
            AgyWebsiteBuilderEngine.selectTechStack("Create a multi-page ecommerce dashboard web app")
        )
    }

    @Test
    fun validator_passesCleanSiteAndCatchesSyntaxAndBrokenAssets() {
        val clean = AgyWebsiteBuilderEngine.validateWebsiteFiles(
            files = mapOf(
                "index.html" to "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width\"><link rel=\"stylesheet\" href=\"styles.css\"></head><body><img src=\"assets/hero.png\"><script src=\"app.js\"></script></body></html>",
                "styles.css" to "body { margin: 0; color: #fff; }",
                "app.js" to "const btn = () => { console.log('ok}'); };"
            ),
            allExistingRelativePaths = setOf("index.html", "styles.css", "app.js", "assets/hero.png")
        )
        assertTrue(clean.passed)
        assertEquals(3, clean.filesChecked)

        val broken = AgyWebsiteBuilderEngine.validateWebsiteFiles(
            files = mapOf(
                "index.html" to "<!DOCTYPE html><html><head></head><body><img src=\"assets/missing.png\"><script>alert(1)</body></html>",
                "styles.css" to "body { color: #fff;",
                "app.js" to "function broken( { return 1; }"
            )
        )
        assertFalse(broken.passed)
        assertTrue(broken.issues.any { it.message.contains("missing.png") })
        assertTrue(broken.issues.any { it.message.contains("Unbalanced CSS braces") })
        assertTrue(broken.issues.any { it.message.contains("Unbalanced JS") || it.message.contains("Unexpected closing") })
        assertTrue(broken.retryHint.isNotBlank())
    }

    @Test
    fun interviewParser_parsesFencedAndTaggedPayloadsAndMatchesVoiceAnswers() {
        val fenced = """
            Here is what I need first:
            ```venom-interview
            {"question":"Which theme do you prefer?","options":["Dark Glass","Light Minimal","Neon Cyan"],"step":1,"totalSteps":2}
            ```
        """.trimIndent()
        val parsed = AgyInterviewParser.parseInterviewPayload(fenced)
        assertNotNull(parsed)
        assertEquals("Which theme do you prefer?", parsed!!.question)
        assertEquals(3, parsed.options.size)
        assertEquals("Light Minimal", AgyInterviewParser.matchVoiceAnswer("option 2", parsed)?.label)
        assertEquals("Dark Glass", AgyInterviewParser.matchVoiceAnswer("dark glass please", parsed)?.label)
        assertEquals("Neon Cyan", AgyInterviewParser.matchVoiceAnswer("teesra", parsed)?.label)

        val speech = AgyInterviewParser.formatForVenomLiveSpeech(parsed)
        assertTrue(speech.contains("Which theme do you prefer?"))
        assertTrue(speech.contains("1) Dark Glass"))
        assertFalse(AgyInterviewParser.stripInterviewBlocks(fenced).contains("venom-interview"))

        val tagged = """[VENOM_INTERVIEW]{"question":"Stack?","options":["HTML","React"]}[/VENOM_INTERVIEW]"""
        assertNotNull(AgyInterviewParser.parseInterviewPayload(tagged))
        assertNull(AgyInterviewParser.parseInterviewPayload("```venom-interview {broken json} ```"))
    }
}
