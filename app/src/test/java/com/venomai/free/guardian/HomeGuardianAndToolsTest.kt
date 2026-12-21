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

    @Test
    fun computeHealthScore_scoresHealthyHotLowStorageAndDuplicates() {
        fun makeReport(tempC: Float, freePct: Float, ramPct: Int, wastedMb: Long, apks: Int): DeepScanReport {
            val health = DeviceHealthSnapshot(
                model = "Test",
                androidVersion = "14",
                sdkInt = 34,
                batteryPct = 70,
                batteryTempC = tempC,
                batteryVoltageMv = 4000,
                batteryHealth = if (tempC >= 45f) "Overheat" else "Good",
                isCharging = false,
                ramUsedMb = 4000,
                ramTotalMb = 8000,
                ramUsedPct = ramPct,
                storageUsedBytes = 50_000_000_000L,
                storageTotalBytes = 100_000_000_000L,
                storageFreeBytes = 50_000_000_000L,
                storageFreePct = freePct,
                networkType = "Wi-Fi",
                tcpPingMs = 24L,
                userAppsCount = 40,
                systemAppsCount = 120
            )
            val dupeGroups = if (wastedMb > 0L) {
                listOf(DuplicateGroup("abc", wastedMb * 1024L * 1024L, listOf("/a", "/b")))
            } else emptyList()
            val apkList = List(apks) { ScannedFileEntry("app$it.apk", "/dl/app$it.apk", 5_000_000L, 0L, false) }
            return DeepScanReport(
                timestampMs = 1L,
                allFilesAccessGranted = true,
                scanMode = "Full",
                scopedStorageNote = "",
                totalFilesScanned = 100,
                totalBytesScanned = 1_000_000L,
                duplicateGroups = dupeGroups,
                totalWastedBytes = wastedMb * 1024L * 1024L,
                largeFiles = emptyList(),
                leftoverApks = apkList,
                emptyFolders = emptyList(),
                categoryBreakdown = emptyList(),
                health = health,
                criticalAlert = null
            )
        }

        val healthy = DeepPhoneScannerEngine.computeHealthScore(makeReport(33f, 40f, 50, 0, 0))
        assertEquals(100, healthy.score)
        assertEquals(HealthGrade.EXCELLENT, healthy.grade)

        val hot = DeepPhoneScannerEngine.computeHealthScore(makeReport(46f, 40f, 50, 0, 0))
        assertTrue(hot.score < healthy.score)
        assertTrue(hot.topFindings.first().contains("critical", ignoreCase = true))

        val severe = DeepPhoneScannerEngine.computeHealthScore(makeReport(46f, 3f, 94, 800, 6))
        assertEquals(HealthGrade.CRITICAL, severe.grade)
        assertEquals(3, severe.topFindings.size)
        assertTrue(severe.score in 0..30)
    }

    @Test
    fun narrationCoalescer_coalescesWhenSpeakingAndRespectsMute() {
        val coalescer = DeepScanNarrationCoalescer()
        val ev1 = DeepScanStageEvent(DeepScanStage.HEALTH_CHECK, "health", 15, "bat=80%")
        val ev2 = DeepScanStageEvent(DeepScanStage.FILE_DISCOVERY, "files", 50, "files=500")
        val ev3 = DeepScanStageEvent(DeepScanStage.PARTIAL_HASH, "hash", 65, "cand=40")

        // When idle & unmuted -> emits immediately
        assertEquals(ev1, coalescer.submit(ev1, isSpeaking = false, isMuted = false))
        // While speaking -> coalesces to ONLY the latest milestone
        assertNull(coalescer.submit(ev2, isSpeaking = true, isMuted = false))
        assertNull(coalescer.submit(ev3, isSpeaking = true, isMuted = false))
        // When idle again -> drains ONLY ev3 (ev2 coalesced away)
        assertEquals(ev3, coalescer.drainPendingIfIdle(isSpeaking = false, isMuted = false))
        assertNull(coalescer.drainPendingIfIdle(isSpeaking = false, isMuted = false))
        // When muted -> drops pending and emits nothing
        assertNull(coalescer.submit(ev2, isSpeaking = true, isMuted = false))
        assertNull(coalescer.submit(ev3, isSpeaking = false, isMuted = true))
        assertNull(coalescer.drainPendingIfIdle(isSpeaking = false, isMuted = false))
    }

    @Test
    fun stageOrder_definesAllSixStrictMilestones() {
        val stages = DeepScanStage.entries
        assertEquals(6, stages.size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), stages.map { it.order })
    }

    @Test
    fun exactFileVault_fastDirectPathListMkdirCopyMoveAndConfirmDelete() {
        val tempDir = Files.createTempDirectory("venom_vault_fast").toFile()
        try {
            val subDir = File(tempDir, "notes")
            assertTrue(ExactFileVaultManager.createDirectory(subDir.absolutePath).isSuccess)
            val src = File(subDir, "demo.txt").apply { writeText("hello venom") }

            val direct = ExactFileVaultManager.matchFromExactPath(src.absolutePath)
            assertNotNull(direct)
            assertEquals("demo.txt", direct!!.name)
            assertEquals(100, direct.matchScore)

            val listed = ExactFileVaultManager.listDirectoryEntries(subDir.absolutePath).getOrNull()
            assertNotNull(listed)
            assertEquals(1, listed!!.size)

            val copied = File(tempDir, "demo_copy.txt")
            assertTrue(ExactFileVaultManager.copyFileSafe(src.absolutePath, copied.absolutePath).isSuccess)
            assertTrue(copied.exists())

            // Unconfirmed move must be rejected
            assertTrue(ExactFileVaultManager.moveOrRenameSafe(copied.absolutePath, File(tempDir, "demo_moved.txt").absolutePath, confirmed = false).isFailure)
            // Confirmed move succeeds
            val moved = File(tempDir, "demo_moved.txt")
            assertTrue(ExactFileVaultManager.moveOrRenameSafe(copied.absolutePath, moved.absolutePath, confirmed = true).isSuccess)
            assertTrue(moved.exists() && !copied.exists())

            // Unconfirmed delete blocked; confirmed delete removes immediately
            val movedMatch = ExactFileVaultManager.matchFromExactPath(moved.absolutePath)!!
            val needConfirm = ExactFileVaultManager.deleteFileConfirmed(movedMatch, userConfirmed = false)
            assertTrue(needConfirm is VaultActionResult.ConfirmationRequired)
            val deleted = ExactFileVaultManager.deleteFileConfirmed(movedMatch, userConfirmed = true)
            assertTrue(deleted is VaultActionResult.Deleted)
            assertFalse(moved.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
