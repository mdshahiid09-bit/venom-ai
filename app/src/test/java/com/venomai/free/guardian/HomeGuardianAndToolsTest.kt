package com.venomai.free.guardian

import com.venomai.free.data.wakeword.WakeWordMatcher
import com.venomai.free.jarvishud.JarvisHudConfig
import com.venomai.free.jarvishud.JarvisHudDisplayMode
import com.venomai.free.jarvishud.JarvisHudLiveDataEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HomeGuardianAndToolsTest {

    @Test
    fun sleepPhrases_matchPhoneticVariants() {
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("theek hai so jaao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("ok so jao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("achha so jaao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("abhi so jaao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("so jati hu"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("open youtube"))
    }

    @Test
    fun homeGuardian_protectedZonesAndAlerts() {
        assertTrue(HomeGuardianPolicy.isProtectedPath("/storage/emulated/0/DCIM/Camera/IMG_001.jpg"))
        assertTrue(HomeGuardianPolicy.isProtectedPath("/storage/emulated/0/Documents/notes.pdf"))
        assertTrue(HomeGuardianPolicy.isProtectedPath("/storage/emulated/0/WhatsApp/Databases/msgstore.db.crypt14"))
        assertTrue(HomeGuardianPolicy.isProtectedPath("/data/data/com.termux/files/home/projects/venom-ai/README.md"))
        assertFalse(HomeGuardianPolicy.isProtectedPath("/storage/emulated/0/Download/old_installer.apk"))

        assertNotNull(HomeGuardianPolicy.evaluateCriticalAlert(45.5f, 40f, 50, false))
        assertNotNull(HomeGuardianPolicy.evaluateCriticalAlert(35.0f, 4.2f, 50, false))
        assertNotNull(HomeGuardianPolicy.evaluateCriticalAlert(35.0f, 40f, 4, false))
        assertNull(HomeGuardianPolicy.evaluateCriticalAlert(35.0f, 40f, 4, true))
        assertNull(HomeGuardianPolicy.evaluateCriticalAlert(39.0f, 20f, 40, false))
    }

    @Test
    fun duplicateSafety_enforcesKeepAtLeastOneCopy() {
        val group = listOf(
            "/storage/emulated/0/Download/a.mp4",
            "/storage/emulated/0/DCIM/Camera/a.mp4",
            "/storage/emulated/0/Movies/a.mp4"
        )
        val (allowed, blocked) = HomeGuardianPolicy.enforceKeepAtLeastOneCopy(group, group.toSet())
        assertEquals(2, allowed.size)
        assertEquals(setOf("/storage/emulated/0/DCIM/Camera/a.mp4"), blocked)
    }

    @Test
    fun sanitizeDisplaySummary_stripsInternalPromptLeak() {
        val leaked = "Web search logged for 'Narendra Modi'. Answer the user directly using your live Google Search grounding knowledge and mention the latest verified facts."
        val cleaned = HomeGuardianPolicy.sanitizeDisplaySummary(leaked, fallback = "Live source attached.")
        assertEquals("Live source attached.", cleaned)

        val realText = "Narendra Modi is the Prime Minister of India since May 2014."
        assertEquals(realText, HomeGuardianPolicy.sanitizeDisplaySummary(realText))
    }

    @Test
    fun streamingDuplicateFinder_groupsIdenticalFilesBySha256() = runBlocking {
        val tempDir = Files.createTempDirectory("venom_dupe_test").toFile()
        try {
            val payload = "VENOM_REAL_DUPLICATE_PAYLOAD_1234567890".repeat(20)
            val f1 = File(tempDir, "copy1.txt").apply { writeText(payload) }
            val f2 = File(tempDir, "copy2.txt").apply { writeText(payload) }
            val f3 = File(tempDir, "unique.txt").apply { writeText(payload + "_DIFF") }

            val groups = StreamingDuplicateFinder.findDuplicates(listOf(f1, f2, f3))
            assertEquals(1, groups.size)
            assertEquals(2, groups.first().paths.size)
            assertEquals(f1.length(), groups.first().wastedBytes)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun exactFileVault_scoresExactMatchAbovePartial() {
        assertEquals(100, ExactFileVaultManager.scoreFileNameMatch("resume.pdf", "resume.pdf"))
        assertEquals(85, ExactFileVaultManager.scoreFileNameMatch("resume", "resume.pdf"))
        assertTrue(
            ExactFileVaultManager.scoreFileNameMatch("report.pdf", "report.pdf") >
                ExactFileVaultManager.scoreFileNameMatch("report.pdf", "annual_report_2026.pdf")
        )
        assertEquals(0, ExactFileVaultManager.scoreFileNameMatch("invoice.pdf", "photo.jpg"))
    }

    @Test
    fun gameCoach_enforces42CThermalGuardAndInterval() {
        val active = GameCoachVisionEngine.startWatching("BGMI", enableGhostTouch = true, currentTempC = 36f)
        assertEquals(GameCoachState.ACTIVE_WATCHING, active.state)
        assertTrue(GameCoachVisionEngine.shouldSendFrameNow(nowMs = 1_000L, currentTempC = 37f))
        assertFalse(GameCoachVisionEngine.shouldSendFrameNow(nowMs = 1_200L, currentTempC = 37f))
        assertFalse(GameCoachVisionEngine.shouldSendFrameNow(nowMs = 3_000L, currentTempC = 42.5f))
        assertEquals(GameCoachState.PAUSED_THERMAL, GameCoachVisionEngine.statusFlow.value.state)
        assertTrue(GameCoachVisionEngine.checkThermalResumeAllowed(39.0f))
        assertFalse(GameCoachVisionEngine.checkThermalResumeAllowed(40.5f))
        GameCoachVisionEngine.stopWatching("test complete")
    }

    @Test
    fun jarvisHudV4_defaultsToFloatingClickThroughAndDedupesHttpsImages() {
        val cfg = JarvisHudConfig()
        assertEquals(JarvisHudDisplayMode.CORNER_HUD, cfg.displayMode)
        assertEquals(5, cfg.configVersion)

        val deduped = JarvisHudLiveDataEngine.dedupeHttpsImageUrls(
            listOf(
                "https://cdn.example.com/a.jpg?w=400",
                "https://cdn.example.com/a.jpg?w=800",
                "http://insecure.example.com/b.jpg",
                "https://cdn.example.com/c.png",
                "https://cdn.example.com/pixel.gif"
            ),
            maxCount = 5
        )
        assertEquals(2, deduped.size)
        assertTrue(deduped.all { it.startsWith("https://") })
    }

    @Test
    fun streamingDuplicateFinder_progressesPast55AndHandlesCancellation() = runBlocking {
        val tempDir = Files.createTempDirectory("venom_dup_progress").toFile()
        try {
            val payload = ByteArray(150_000) { idx -> (idx % 251).toByte() }
            val a = File(tempDir, "copy_a.bin").apply { writeBytes(payload) }
            val b = File(tempDir, "copy_b.bin").apply { writeBytes(payload) }
            val stages = mutableListOf<Int>()
            val result = StreamingDuplicateFinder.findDuplicatesWithStats(
                files = listOf(a, b),
                isCancelled = { false },
                onStageProgress = { pct, _, _, _, _ -> stages += pct }
            )
            assertEquals(1, result.groups.size)
            assertTrue("Expected progress > 55 and reaching 90, got $stages", stages.any { it > 55 } && stages.last() == 90)

            var cancelled = false
            try {
                StreamingDuplicateFinder.findDuplicatesWithStats(
                    files = listOf(a, b),
                    isCancelled = { true }
                )
            } catch (_: kotlinx.coroutines.CancellationException) {
                cancelled = true
            }
            assertTrue("Expected CancellationException when cancelled", cancelled)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun adminEntitlement_resolvesUnlimitedEvenWithoutLicenseKey() {
        val emptyLic = com.venomai.free.data.model.CustomerLicenseState()
        val freeEnt = com.venomai.free.data.model.PlanEntitlementEngine.resolve(emptyLic, isVerifiedAdmin = false)
        assertEquals(com.venomai.free.data.model.PlanTier.FREE, freeEnt.effectivePlan)
        assertFalse(freeEnt.isAdminUnlimited)

        val adminEnt = com.venomai.free.data.model.PlanEntitlementEngine.resolve(emptyLic, isVerifiedAdmin = true)
        assertEquals(com.venomai.free.data.model.PlanTier.MAX, adminEnt.effectivePlan)
        assertTrue(adminEnt.isAdminUnlimited)
        assertTrue(adminEnt.allToolsAllowed)
    }

    @Test
    fun gameCoach_frameDiffSkipsIdenticalConsecutiveFrames() {
        GameCoachVisionEngine.stopWatching("reset")
        GameCoachVisionEngine.startWatching("Free Fire", enableGhostTouch = true, currentTempC = 36f)
        val frameA = ByteArray(2048) { (it % 199).toByte() }
        val frameB = ByteArray(2048) { ((it + 37) % 199).toByte() }

        assertTrue(GameCoachVisionEngine.shouldEncodeAndSendFrame(nowMs = 2_000L, currentTempC = 37f, frameBytes = frameA))
        assertFalse(GameCoachVisionEngine.shouldEncodeAndSendFrame(nowMs = 4_000L, currentTempC = 37f, frameBytes = frameA))
        assertTrue(GameCoachVisionEngine.shouldEncodeAndSendFrame(nowMs = 6_000L, currentTempC = 37f, frameBytes = frameB))
        assertFalse(GameCoachVisionEngine.shouldEncodeAndSendFrame(nowMs = 8_000L, currentTempC = 42.1f, frameBytes = frameA))
        assertEquals(GameCoachState.PAUSED_THERMAL, GameCoachVisionEngine.statusFlow.value.state)
        GameCoachVisionEngine.stopWatching("test done")
    }

    @Test
    fun deepScanUiModel_mapsAllStagesCleanly() {
        val running5 = DeepScanSelectionHelper.mapProgressToUiModel(
            DeepScanProgress(isRunning = true, progressPct = 5, currentStep = "Collecting device health..."),
            null
        )
        assertEquals(DeepScanCardPhase.RUNNING, running5.phase)
        assertEquals(5, running5.progressPct)

        val running58 = DeepScanSelectionHelper.mapProgressToUiModel(
            DeepScanProgress(isRunning = true, progressPct = 58, currentStep = "Checking file sizes...", filesScanned = 420),
            null
        )
        assertEquals(DeepScanCardPhase.RUNNING, running58.phase)
        assertEquals(58, running58.progressPct)
        assertEquals(420, running58.filesCount)

        val cancelled = DeepScanSelectionHelper.mapProgressToUiModel(
            DeepScanProgress(isRunning = false, progressPct = 62, cancelled = true, currentStep = "Scan cancelled"),
            null
        )
        assertEquals(DeepScanCardPhase.CANCELLED, cancelled.phase)

        val errored = DeepScanSelectionHelper.mapProgressToUiModel(
            DeepScanProgress(isRunning = false, progressPct = 40, error = "Permission denied", currentStep = "Scan failed"),
            null
        )
        assertEquals(DeepScanCardPhase.ERROR, errored.phase)
        assertEquals("Permission denied", errored.errorText)
    }

    @Test
    fun wakeWordToolVisualRouting_mapsAllMajorToolsConsistently() {
        assertEquals(WakeWordToolVisualRoute.DEEP_SCAN_CARD, routeToolToOverlayVisual("deep_phone_scan"))
        assertEquals(WakeWordToolVisualRoute.FILE_VAULT_CARD, routeToolToOverlayVisual("find_manage_file"))
        assertEquals(WakeWordToolVisualRoute.GAME_COACH_HUD, routeToolToOverlayVisual("game_mode_vision"))
        assertEquals(WakeWordToolVisualRoute.WEB_INTEL_HUD, routeToolToOverlayVisual("web_search_tool"))
        assertEquals(WakeWordToolVisualRoute.LOCATION_HUD, routeToolToOverlayVisual("get_exact_location"))
        assertEquals(WakeWordToolVisualRoute.DEFAULT_OVERLAY, routeToolToOverlayVisual("set_torch"))
    }

    @Test
    fun deepScanSelectionHelper_enforcesKeepAtLeastOneCopy() {
        val group = listOf("/storage/emulated/0/Download/a.jpg", "/storage/emulated/0/Download/b.jpg")
        val (sel1, msg1) = DeepScanSelectionHelper.toggleDuplicateSelection(group, emptySet(), group[0])
        assertEquals(setOf(group[0]), sel1)
        assertNull(msg1)

        // Attempting to select the ONLY remaining copy must be blocked
        val (sel2, msg2) = DeepScanSelectionHelper.toggleDuplicateSelection(group, sel1, group[1])
        assertEquals(setOf(group[0]), sel2)
        assertNotNull(msg2)

        // Unchecking works freely
        val (sel3, msg3) = DeepScanSelectionHelper.toggleDuplicateSelection(group, sel1, group[0])
        assertTrue(sel3.isEmpty())
        assertNull(msg3)
    }
}
