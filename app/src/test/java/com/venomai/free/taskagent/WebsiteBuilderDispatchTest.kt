package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WebsiteBuilderDispatchTest {

    @Test
    fun singleFlightLockBlocksConcurrentDispatchWithAlreadyRunning() {
        var now = 10_000L
        val guard = TaskDispatchGuard(dedupWindowMs = 60_000L, nowProvider = { now })

        val first = guard.tryAcquire("Gym website banao")
        assertTrue(first is TaskDispatchDecision.Allowed)

        val second = guard.tryAcquire("Portfolio website banao")
        assertTrue(second is TaskDispatchDecision.BlockedAlreadyRunning)
        assertTrue((second as TaskDispatchDecision.BlockedAlreadyRunning).message.startsWith("ALREADY_RUNNING"))

        guard.release()
        assertFalse(guard.isActive())
    }

    @Test
    fun dedupWindowBlocksIdenticalPromptWithin60Seconds() {
        var now = 50_000L
        val guard = TaskDispatchGuard(dedupWindowMs = 60_000L, nowProvider = { now })

        assertTrue(guard.tryAcquire("Gym website   banao") is TaskDispatchDecision.Allowed)
        guard.release()

        now += 15_000L
        val dup = guard.tryAcquire("  gym WEBSITE banao ")
        assertTrue(dup is TaskDispatchDecision.BlockedDuplicate)
        assertTrue((dup as TaskDispatchDecision.BlockedDuplicate).message.startsWith("DUPLICATE_BLOCKED"))

        now += 50_000L // past 60s total
        assertTrue(guard.tryAcquire("gym website banao") is TaskDispatchDecision.Allowed)
        guard.release()
    }

    @Test
    fun activeProjectContextReusedForEditsAndResetForNewSite() {
        val active = "/root/VenomProjects/gym-pro"
        val (editDir, isEdit) = WebsiteBuilderHelper.resolveProjectDirectory(
            prompt = "Header ka color blue karo aur pricing section add karo",
            activeWebsiteProjectDir = active,
            projectsRootDir = "/root/VenomProjects"
        )
        assertTrue(isEdit)
        assertEquals(active, editDir)

        val (newDir, isNewEdit) = WebsiteBuilderHelper.resolveProjectDirectory(
            prompt = "Create a website for coffee shop",
            activeWebsiteProjectDir = active,
            projectsRootDir = "/root/VenomProjects"
        )
        assertFalse(isNewEdit)
        assertTrue(newDir.startsWith("/root/VenomProjects/"))
    }

    @Test
    fun htmlVsReactDistPreviewRootResolutionWorks() {
        val tmpRoot = Files.createTempDirectory("venom_web_test").toFile()
        try {
            assertNull(WebsiteBuilderHelper.resolveVerifiedPreviewRoot(tmpRoot))

            val htmlIdx = File(tmpRoot, "index.html")
            htmlIdx.writeText("<html><body>Hello</body></html>")
            assertEquals(tmpRoot, WebsiteBuilderHelper.resolveVerifiedPreviewRoot(tmpRoot))

            val distDir = File(tmpRoot, "dist").apply { mkdirs() }
            File(distDir, "index.html").writeText("<html><body>React Dist</body></html>")
            assertEquals(distDir, WebsiteBuilderHelper.resolveVerifiedPreviewRoot(tmpRoot))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
