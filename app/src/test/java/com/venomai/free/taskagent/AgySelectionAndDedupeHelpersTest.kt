package com.venomai.free.taskagent

import com.venomai.free.taskagent.liveactivity.AgyChangedFileRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgySelectionAndDedupeHelpersTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    // -----------------------------------------------------------------------
    // 1. Effort levels & model-effort resolution
    // -----------------------------------------------------------------------

    @Test
    fun supportedEffortsMatchAgyCliHelpWithoutMaxAndWithXhigh() {
        val ids = AgySelectionAndDedupeHelpers.SUPPORTED_EFFORT_OPTIONS.map { it.id }
        assertEquals(listOf("none", "low", "medium", "high", "xhigh"), ids)
        assertFalse("max" in ids)
        val xhighOpt = AgySelectionAndDedupeHelpers.SUPPORTED_EFFORT_OPTIONS.first { it.id == "xhigh" }
        assertEquals("xhigh", xhighOpt.label)
        assertEquals("xhigh", xhighOpt.shortLabel)
    }

    @Test
    fun normalizeEffortHandlesInvalidMaxAndCaseVariations() {
        assertEquals("high", AgySelectionAndDedupeHelpers.normalizeEffort(""))
        assertEquals("high", AgySelectionAndDedupeHelpers.normalizeEffort("ultra-turbo"))
        assertEquals("high", AgySelectionAndDedupeHelpers.normalizeEffort("max"))
        assertEquals("xhigh", AgySelectionAndDedupeHelpers.normalizeEffort("  XHigh "))
        assertEquals("none", AgySelectionAndDedupeHelpers.normalizeEffort("NONE"))
    }

    @Test
    fun resolveModelForEffortSwitchesToRealSiblingVariantWhenAvailable() {
        val models = listOf(
            "gemini-helium-low",
            "gemini-helium-medium",
            "gemini-helium-high",
            "gemini-helium-xhigh"
        )
        val (nextModel, nextEff) = AgySelectionAndDedupeHelpers.resolveModelForEffort(
            currentModel = "gemini-helium-high",
            targetEffort = "medium",
            availableModels = models
        )
        assertEquals("gemini-helium-medium", nextModel)
        assertEquals("medium", nextEff)
    }

    @Test
    fun resolveModelForEffortKeepsModelWhenNoSiblingVariantExistsAndRejectsMax() {
        val models = listOf("gemini-helium-low", "gemini-helium-high")
        val (nextModel, nextEff) = AgySelectionAndDedupeHelpers.resolveModelForEffort(
            currentModel = "gemini-helium-high",
            targetEffort = "xhigh",
            availableModels = models
        )
        assertEquals("gemini-helium-high", nextModel)
        assertEquals("xhigh", nextEff)

        val (maxModel, maxEff) = AgySelectionAndDedupeHelpers.resolveModelForEffort(
            currentModel = "gemini-helium-low",
            targetEffort = "max",
            availableModels = models
        )
        assertEquals("gemini-helium-high", maxModel)
        assertEquals("high", maxEff)
    }

    @Test
    fun resolveRealAvailableModelsNeverInjectsHardcodedFakesOrPrefixedLabels() {
        assertTrue(
            AgySelectionAndDedupeHelpers.resolveRealAvailableModels(emptyList(), "").isEmpty()
        )
        val cleaned = AgySelectionAndDedupeHelpers.resolveRealAvailableModels(
            discoveredModels = listOf(
                "gemini-helium-high",
                "gemini-helium-high",
                "Antigravity CLI • gemini-helium-high",
                "models/gemini-4-hydrogen-medium",
                "  "
            ),
            activeModel = "Antigravity CLI • gemini-helium-high"
        )
        assertEquals(listOf("gemini-helium-high", "gemini-4-hydrogen-medium"), cleaned)
    }

    @Test
    fun effectiveDisplayedEffortReadsEmbeddedSuffixOrFallback() {
        assertEquals("xhigh", AgySelectionAndDedupeHelpers.effectiveDisplayedEffort("gemini-helium-xhigh", "low"))
        assertEquals("medium", AgySelectionAndDedupeHelpers.effectiveDisplayedEffort("custom-model", "medium"))
    }

    // -----------------------------------------------------------------------
    // 2. Canonical path normalization & artifact deduplication
    // -----------------------------------------------------------------------

    @Test
    fun normalizeArtifactPathCollapsesDotsSlashesAndProotRootfs() {
        assertEquals(
            "/root/site/index.html",
            AgySelectionAndDedupeHelpers.normalizeArtifactPath(
                "/data/app/rootfs//root/site/./sub/../index.html",
                prootRootfsDir = "/data/app/rootfs"
            )
        )
        assertEquals(
            "/root/site/index.html",
            AgySelectionAndDedupeHelpers.normalizeArtifactPath(
                "file:///root/site/index.html",
                prootRootfsDir = "/data/app/rootfs"
            )
        )
    }

    @Test
    fun deduplicateArtifactsCollapsesDuplicateIndexHtmlAndKeepsRichestEntry() {
        val dir = tempDir.newFolder("site")
        val indexFile = dir.resolve("index.html").apply { writeText("<html>ok</html>") }
        val dupList = listOf(
            TaskMediaArtifact(
                id = "1",
                displayName = "index.html",
                localPath = "${dir.absolutePath}//./index.html",
                mimeType = "text/html",
                mediaType = TaskMediaType.FILE,
                sizeBytes = 10L
            ),
            TaskMediaArtifact(
                id = "2",
                displayName = "index.html",
                localPath = indexFile.absolutePath,
                mimeType = "text/html",
                mediaType = TaskMediaType.FILE,
                sizeBytes = indexFile.length()
            ),
            TaskMediaArtifact(
                id = "3",
                displayName = "styles.css",
                localPath = "${dir.absolutePath}/styles.css",
                mimeType = "text/css",
                mediaType = TaskMediaType.FILE,
                sizeBytes = 50L
            )
        )
        val deduped = AgySelectionAndDedupeHelpers.deduplicateArtifacts(dupList)
        assertEquals(2, deduped.size)
        assertEquals(listOf("index.html", "styles.css"), deduped.map { it.displayName })
        assertEquals(indexFile.length(), deduped.first().sizeBytes)
    }

    @Test
    fun deduplicateChangedFilesRemovesDuplicateEntries() {
        val changed = listOf(
            AgyChangedFileRecord(path = "index.html", absolutePath = "/ws/site/./index.html", changeType = "CREATED", addedLines = 10),
            AgyChangedFileRecord(path = "index.html", absolutePath = "/ws/site/index.html", changeType = "CREATED", addedLines = 42, diffText = "@@ -0,0 +1,42 @@")
        )
        val out = AgySelectionAndDedupeHelpers.deduplicateChangedFiles(changed)
        assertEquals(1, out.size)
        assertEquals("@@ -0,0 +1,42 @@", out.first().diffText)
    }

    @Test
    fun filterInlineArtifactsHidesFilesAlreadyCoveredByTurnSummaryButKeepsImagesAndUploads() {
        val covered = AgySelectionAndDedupeHelpers.buildCoveredPathSet(
            listOf(
                AgyChangedFileRecord(
                    path = "site/index.html",
                    absolutePath = "/ws/site/index.html",
                    changeType = "CREATED",
                    addedLines = 30
                )
            )
        )
        val artifacts = listOf(
            TaskMediaArtifact("a1", "index.html", "/ws/site/./index.html", "text/html", TaskMediaType.FILE, 120L),
            TaskMediaArtifact("a2", "index.html", "/ws/site/index.html", "text/html", TaskMediaType.FILE, 120L),
            TaskMediaArtifact("a3", "preview.png", "/ws/site/preview.png", "image/png", TaskMediaType.IMAGE, 2048L),
            TaskMediaArtifact("a4", "notes.pdf", "/ws/notes.pdf", "application/pdf", TaskMediaType.PDF, 512L, isUserUploaded = true)
        )
        val visible = AgySelectionAndDedupeHelpers.filterInlineArtifactsExcludingSummary(
            artifacts = artifacts,
            summaryCoveredPaths = covered,
            isUserMessage = false
        )
        assertEquals(listOf("preview.png", "notes.pdf"), visible.map { it.displayName })
        assertFalse(visible.any { it.displayName == "index.html" })
    }

    @Test
    fun countUniqueArtifactsDeduplicatesAcrossMessages() {
        val msgs = listOf(
            TaskChatMessage(
                id = "m1",
                role = TaskMessageRole.ASSISTANT,
                text = "Created",
                artifacts = listOf(
                    TaskMediaArtifact("1", "index.html", "/ws/index.html", "text/html", TaskMediaType.FILE, 100L),
                    TaskMediaArtifact("2", "index.html", "/ws/./index.html", "text/html", TaskMediaType.FILE, 100L)
                )
            ),
            TaskChatMessage(
                id = "m2",
                role = TaskMessageRole.ASSISTANT,
                text = "Updated",
                artifacts = listOf(
                    TaskMediaArtifact("3", "index.html", "/ws/index.html", "text/html", TaskMediaType.FILE, 120L),
                    TaskMediaArtifact("4", "app.js", "/ws/app.js", "application/javascript", TaskMediaType.FILE, 80L)
                )
            )
        )
        assertEquals(2, AgySelectionAndDedupeHelpers.countUniqueArtifacts(msgs))
    }
}
