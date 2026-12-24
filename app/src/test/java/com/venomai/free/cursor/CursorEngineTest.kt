package com.venomai.free.cursor

import com.venomai.free.automation.VerifiedOutcomeType
import com.venomai.free.brain.SystemPromptEngine
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import com.venomai.free.data.remote.RemoteSupportLinks
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorEngineTest {

    private fun newDummyLiveClient(): GeminiLiveClient = GeminiLiveClient(
        object : GeminiLiveClient.Listener {
            override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {}
            override fun onAudioChunkReceived(sessionId: Long, responseId: String, chunkIndex: Int, pcmBytes: ByteArray) {}
            override fun onInputTranscription(text: String) {}
            override fun onOutputTranscription(text: String) {}
            override fun onModelTextPart(text: String) {}
            override fun onToolCalls(calls: List<LiveFunctionCall>) {}
            override fun onInterrupted(sessionId: Long, responseId: String?) {}
            override fun onTurnComplete(sessionId: Long, responseId: String?) {}
            override fun onDisconnected(code: Int, reason: String) {}
            override fun onError(message: String) {}
        }
    )

    @Test
    fun android15PassthroughSafetyAndPopupDisabledByDefault() {
        val defaults = CursorSettings()
        assertTrue("pureArrowOnly must default true", defaults.pureArrowOnly)
        assertFalse("statusPillEnabled must default false", defaults.statusPillEnabled)
        assertFalse("showMissionPopup must default false", defaults.showMissionPopup)
        assertTrue(
            "Overlay alpha must stay strictly <= 0.80f for Android 12-15 MAXIMUM_OBSCURING_OPACITY_FOR_TOUCH",
            CursorPathPlanner.OVERLAY_MAX_SAFE_ALPHA <= 0.80f
        )
        assertTrue(defaults.bankingWarningLockedOn)
        assertTrue(defaults.riskyActionConfirmLockedOn)
    }

    @Test
    fun fastHumanGlideTimingAndOvershootEasingStayWithin140To220Ms() {
        val shortDur = CursorPathPlanner.computeHumanGlideDurationMs(CursorPoint(100f, 100f), CursorPoint(180f, 140f))
        val longDur = CursorPathPlanner.computeHumanGlideDurationMs(CursorPoint(60f, 80f), CursorPoint(1020f, 2200f))
        assertTrue("Short glide must be >= 140ms: $shortDur", shortDur in 140L..220L)
        assertTrue("Long glide must be <= 220ms: $longDur", longDur in 140L..220L)
        assertEquals(180L, CursorSpeedPreset.BALANCED.glideDurationMs)
        assertEquals(140L, CursorSpeedPreset.FAST.glideDurationMs)
        assertTrue(CursorPathPlanner.HUMAN_TAP_GESTURE_MS in 60L..100L)
        assertTrue(CursorPathPlanner.HUMAN_SCROLL_DRAG_MS in 200L..320L)
        assertTrue(CursorPathPlanner.HUMAN_VERIFY_SETTLE_MS in 100L..200L)

        // Slight natural overshoot mid-curve settling exactly at 1.0f
        assertEquals(0f, CursorPathPlanner.easeHumanOvershoot(0f), 0.001f)
        assertEquals(1f, CursorPathPlanner.easeHumanOvershoot(1f), 0.001f)
        assertTrue(CursorPathPlanner.easeHumanOvershoot(0.8f) > 0.99f)
    }

    @Test
    fun duplicateDotsDisambiguatesByOrdinalPositionContextAndFlagsTrueAmbiguity() {
        val dots = listOf(
            // Invisible node must ALWAYS be rejected
            CursorUiNodeInfo(
                contentDescription = "More options",
                isClickable = true,
                isVisibleToUser = false,
                contextLabel = "Hidden Ad",
                left = 960, top = 120, right = 1040, bottom = 200
            ),
            // 0x0 node must ALWAYS be rejected
            CursorUiNodeInfo(
                contentDescription = "More options",
                isClickable = true,
                isVisibleToUser = true,
                contextLabel = "Zero Bounds",
                left = 960, top = 220, right = 960, bottom = 220
            ),
            // #1 visible dot (top-right)
            CursorUiNodeInfo(
                contentDescription = "More options",
                isClickable = true,
                contextLabel = "Music Mix",
                left = 960, top = 400, right = 1040, bottom = 480
            ),
            // #2 visible dot (middle-right)
            CursorUiNodeInfo(
                contentDescription = "More options",
                isClickable = true,
                contextLabel = "Cricket Highlights",
                left = 960, top = 1050, right = 1040, bottom = 1130
            ),
            // #3 visible dot (bottom-right)
            CursorUiNodeInfo(
                contentDescription = "More options",
                isClickable = true,
                contextLabel = "Tech News",
                left = 960, top = 1750, right = 1040, bottom = 1830
            )
        )

        // True ambiguous tie -> must NOT click blindly!
        val tie = CursorHybridTargetResolver.resolveTargetDetailed(
            query = "more options",
            nodes = dots,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertTrue("Duplicate dots without cue must return ambiguous=true", tie.ambiguous)
        assertEquals(3, tie.candidateCount)
        assertEquals(null, tie.target)
        assertTrue(tie.reason.contains("3"))

        // Ordinal cue: "second more options" -> picks Cricket Highlights dot (#2)
        val second = CursorHybridTargetResolver.resolveTargetDetailed(
            query = "second more options",
            nodes = dots,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertFalse(second.ambiguous)
        assertNotNull(second.target)
        assertEquals(1090f, second.target!!.point.y, 1f)

        // Spatial cue: "bottom right more options" -> picks Tech News dot (#3)
        val bottomRight = CursorHybridTargetResolver.resolveTargetDetailed(
            query = "bottom right more options",
            nodes = dots,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertFalse(bottomRight.ambiguous)
        assertNotNull(bottomRight.target)
        assertEquals(1790f, bottomRight.target!!.point.y, 1f)

        // Context row label cue: "Cricket Highlights more options" -> picks #2
        val byCtx = CursorHybridTargetResolver.resolveTargetDetailed(
            query = "Cricket Highlights more options",
            nodes = dots,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertFalse(byCtx.ambiguous)
        assertNotNull(byCtx.target)
        assertEquals(1090f, byCtx.target!!.point.y, 1f)
    }

    @Test
    fun freeCursorMoveCommandsComputeValidClampedPathsWithoutAccidentalClicks() {
        val cur = CursorPoint(540f, 1200f)
        val commands = listOf(
            "move_left", "move_right", "move_up", "move_down", "move_center",
            "top_left", "top_right", "bottom_left", "bottom_right", "move_circle", "wave", "demo"
        )
        commands.forEach { cmd ->
            val pts = CursorPathPlanner.resolveFreeMoveWaypoints(cmd, cur, 1080, 2400)
            assertTrue("Expected waypoints for '$cmd'", pts.isNotEmpty())
            pts.forEach { pt ->
                assertTrue("x out of bounds for '$cmd': ${pt.x}", pt.x in CursorPathPlanner.MIN_MARGIN_PX..(1080f - CursorPathPlanner.MIN_MARGIN_PX))
                assertTrue("y out of bounds for '$cmd': ${pt.y}", pt.y in CursorPathPlanner.MIN_MARGIN_PX..(2400f - CursorPathPlanner.MIN_MARGIN_PX))
            }
        }
        assertEquals(5, CursorPathPlanner.resolveFreeMoveWaypoints("circle", cur, 1080, 2400).size)
    }

    @Test
    fun normalAndGirlfriendPromptsRetainCursorAwarenessAndFullHonestDirective() {
        val client = newDummyLiveClient()
        val scenarios = listOf(
            Triple("normal-compact-3.8", VenomSettings(modelId = "gemini-3.8-live"), GirlfriendModeConfig(enabled = false)),
            Triple("gf-compact-3.8", VenomSettings(modelId = "gemini-3.8-live"), GirlfriendModeConfig(enabled = true, companionName = "Rani", addressUserAs = "Baby")),
            Triple("gf-full-2.5", VenomSettings(modelId = "gemini-2.5-flash-native-audio-preview-12-2025"), GirlfriendModeConfig(enabled = true, companionName = "Rani", addressUserAs = "Baby"))
        )
        scenarios.forEach { (label, settings, gf) ->
            val raw = client.buildSetupPayload(
                settings = settings,
                memories = emptyList(),
                recentContext = emptyList(),
                userProfile = UserPersonalProfile(gender = "Male"),
                customInstructions = GlobalCustomInstructionsConfig(),
                girlfriendMode = gf,
                licenseState = CustomerLicenseState(),
                supportLinks = RemoteSupportLinks(),
                freePlanPolicy = RemoteFreePlanPolicy(),
                adminDiagnosticContext = "",
                plans = emptyList(),
                featureFlags = RemoteFeatureFlags()
            )
            val setup = Json.parseToJsonElement(raw).jsonObject["setup"]!!.jsonObject
            val sysText = setup["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray
                .joinToString("\n") { it.jsonObject["text"]!!.jsonPrimitive.content }

            assertTrue("[$label] must include LIVE VISUAL AI CURSOR awareness", sysText.contains("LIVE VISUAL AI CURSOR"))
            assertTrue("[$label] must include UNIVERSAL CURSOR-FIRST routing", sysText.contains("UNIVERSAL CURSOR-FIRST"))
            assertTrue("[$label] must mention web_search_tool, send_whatsapp_message and skip_ad", sysText.contains("web_search_tool") && sysText.contains("send_whatsapp_message") && sysText.contains("skip_ad"))
            assertTrue("[$label] must mention move_circle", sysText.contains("move_circle"))
            assertTrue("[$label] must retain FULL HONEST_COMMAND_EXECUTION_DIRECTIVE without truncation", sysText.contains(GeminiLiveClient.HONEST_COMMAND_EXECUTION_DIRECTIVE))
        }

        // Verify SystemPromptEngine preserves both cursor awareness and 'main kar rahi hoon'
        val sp = SystemPromptEngine().assemble(
            settings = VenomSettings(preferredLanguageId = "hinglish"),
            memories = emptyList(),
            recentContext = emptyList(),
            userProfile = UserPersonalProfile(gender = "Boy")
        )
        assertTrue(sp.contains("main kar rahi hoon"))
        assertTrue(sp.contains("LIVE VISUAL AI CURSOR"))
    }

    @Test
    fun desktopArrowHotspotAlignsExactTipAndClampsBoundsAcrossOrientationSwap() {
        val hotspot = CursorPathPlanner.hotspotToCanvasOffset(540f, 960f)
        assertEquals(540f, hotspot.x, 0.001f)
        assertEquals(960f, hotspot.y, 0.001f)

        val start = CursorPoint(-50f, 3000f)
        val end = CursorPoint(1200f, -100f)
        val path = CursorPathPlanner.buildGlidePath(start, end, 1080, 2400, steps = 20)
        assertEquals(21, path.size)
        val clampedStart = CursorPathPlanner.clampToBounds(start, 1080, 2400)
        val clampedEnd = CursorPathPlanner.clampToBounds(end, 1080, 2400)
        assertEquals(clampedStart.x, path.first().x, 0.01f)
        assertEquals(clampedStart.y, path.first().y, 0.01f)
        assertEquals(clampedEnd.x, path.last().x, 0.01f)
        assertEquals(clampedEnd.y, path.last().y, 0.01f)

        val reset = CursorPathPlanner.resetForOrientationChange(
            current = CursorPoint(980f, 2200f),
            oldWidthPx = 1080,
            oldHeightPx = 2400,
            newWidthPx = 2400,
            newHeightPx = 1080
        )
        assertTrue(reset.trailPoints.isEmpty())
        assertEquals(0f, reset.rippleProgress, 0.001f)
        assertTrue(reset.position.x in CursorPathPlanner.MIN_MARGIN_PX..(2400f - CursorPathPlanner.MIN_MARGIN_PX))
        assertTrue(reset.position.y in CursorPathPlanner.MIN_MARGIN_PX..(1080f - CursorPathPlanner.MIN_MARGIN_PX))
    }

    @Test
    fun smartYieldSuppressesSelfGesturesExtendsOnRepeatedUserTouchesAndFlagsReobserve() {
        val yield = CursorSmartYieldController(yieldDurationMs = 3_000L, selfGestureBufferMs = 180L)

        // Venom dispatches a 100ms tap at t=1000ms -> suppressed until t=1280ms
        yield.recordSelfGestureDispatch(nowMs = 1_000L, gestureDurationMs = 100L)
        assertFalse("Self-gesture echo must be suppressed", yield.onOutsideTouchEvent(nowMs = 1_200L))
        assertFalse(yield.isYielding(nowMs = 1_200L))

        // Genuine user touch at t=1500ms -> yields for 3s (until t=4500ms)
        assertTrue("Genuine user touch must trigger Smart Yield", yield.onOutsideTouchEvent(nowMs = 1_500L))
        assertTrue(yield.isYielding(nowMs = 2_000L))
        assertEquals(3, yield.remainingYieldSeconds(nowMs = 2_000L))

        // Repeated user touch at t=3000ms extends yield window to t=6000ms
        assertTrue(yield.onOutsideTouchEvent(nowMs = 3_000L))
        assertTrue(yield.isYielding(nowMs = 5_900L))
        assertFalse(yield.isYielding(nowMs = 6_001L))

        // Coordinator must re-observe current screen once yield finishes
        assertTrue(yield.consumeNeedsReobserve())
        assertFalse(yield.consumeNeedsReobserve())
    }

    @Test
    fun hybridTargetResolverHandlesUiTreeVisionFallbackAndUnlabeledYouTubeSearchIcon() {
        val uiNodes = listOf(
            CursorUiNodeInfo(
                text = "Home",
                contentDescription = "Home",
                isClickable = true,
                left = 40, top = 2100, right = 240, bottom = 2260
            ),
            CursorUiNodeInfo(
                text = "Search",
                contentDescription = "Search YouTube",
                viewId = "com.google.android.youtube:id/menu_item_1",
                className = "android.widget.ImageView",
                isClickable = true,
                left = 800, top = 90, right = 940, bottom = 210
            )
        )

        val uiHit = CursorHybridTargetResolver.resolveTarget(
            query = "search",
            nodes = uiNodes,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            packageName = "com.google.android.youtube"
        )
        assertNotNull(uiHit)
        assertEquals(CursorTargetSource.UI_TREE, uiHit!!.source)
        assertEquals(870f, uiHit.point.x, 0.5f)
        assertEquals(150f, uiHit.point.y, 0.5f)

        // Vision fallback when UI tree is empty / unlabeled
        val visionHit = CursorHybridTargetResolver.resolveTarget(
            query = "search",
            nodes = emptyList(),
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            packageName = "com.google.android.youtube",
            visionFallbackPoint = CursorPoint(890f, 165f)
        )
        assertNotNull(visionHit)
        assertEquals(CursorTargetSource.VISION_FALLBACK, visionHit!!.source)

        // Icon heuristic for unlabeled YouTube magnifying glass icon
        val iconHit = CursorHybridTargetResolver.resolveTarget(
            query = "search",
            nodes = emptyList(),
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            packageName = "com.google.android.youtube"
        )
        assertNotNull(iconHit)
        assertEquals(CursorTargetSource.ICON_HEURISTIC, iconHit!!.source)
        assertTrue(iconHit.point.x in 700f..1050f && iconHit.point.y in 28f..300f)
    }

    @Test
    fun synchronizedOrderGlidesBeforeGestureEnforcesCapsAndReobservesAfterYield() = runBlocking {
        val events = mutableListOf<String>()
        val yield = CursorSmartYieldController()
        var clock = 1_000L
        yield.onOutsideTouchEvent(nowMs = 1_000L) // Start 3s yield

        var reobserved = false
        val result = CursorStepRunner.runPlan(
            steps = listOf(
                CursorActionStep(id = "s1", actionType = CursorActionType.TAP, label = "Open search", targetText = "search")
            ),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            smartYieldController = yield,
            nowMsProvider = { clock },
            onWaitForYield = {
                events += "yield_wait"
                clock += 3_100L // advance past 3s yield
            },
            onReobserveAfterYield = { step ->
                reobserved = true
                events += "reobserve"
                step
            },
            onAnimateStep = {
                events += "glide"
                true
            },
            onExecuteStep = {
                events += "gesture"
                VerifiedOutcomeType.VERIFIED_SUCCESS
            },
            onVerifyStep = {
                events += "verify"
                true
            },
            isEmergencyCancelled = { false }
        )

        assertEquals(CursorTaskStatus.COMPLETED, result.status)
        assertTrue(reobserved)
        assertEquals(listOf("yield_wait", "reobserve", "glide", "gesture", "verify"), events)

        // Cap enforcement: MAX_STEPS = 8 & MAX_RETRIES_PER_STEP = 2
        val twelveSteps = (1..12).map { i -> CursorActionStep(id = "c$i", actionType = CursorActionType.TAP, label = "Item $i") }
        val capRes = CursorStepRunner.runPlan(
            steps = twelveSteps,
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.CAP_REACHED, capRes.status)
        assertEquals(CursorPathPlanner.MAX_STEPS, capRes.stepsExecuted)

        var attempts = 0
        val retryRes = CursorStepRunner.runPlan(
            steps = listOf(CursorActionStep(id = "f1", actionType = CursorActionType.TAP, label = "Open card")),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = {
                attempts++
                VerifiedOutcomeType.FAILED
            }
        )
        assertEquals(CursorTaskStatus.FAILED, retryRes.status)
        assertEquals(CursorPathPlanner.MAX_RETRIES_PER_STEP, retryRes.retriesUsed)
        assertEquals(CursorPathPlanner.MAX_RETRIES_PER_STEP + 1, attempts)
    }

    @Test
    fun missionControlPopupReducerFormatsLiveStateHistoryAndPauseResumeStop() {
        var state = CursorMissionSnapshot(
            visible = true,
            foregroundApp = "YouTube",
            controlBadge = CursorControlBadge.YIELDING,
            yieldRemainingSec = 3,
            currentStep = 2,
            totalSteps = 8,
            taskTitle = "Search video"
        )
        assertEquals("Yielding · 3s", MissionControlStateReducer.formatBadgeText(state.controlBadge, state.yieldRemainingSec))
        assertEquals("Step 2 / 8", MissionControlStateReducer.formatStepCounter(state.currentStep, state.totalSteps))

        repeat(7) { idx ->
            state = state.copy(historyLines = MissionControlStateReducer.appendHistory(state.historyLines, "Action $idx"))
        }
        assertEquals(5, state.historyLines.size)

        val paused = MissionControlStateReducer.applyPause(state, "Paused")
        assertTrue(paused.isPaused)
        assertEquals(CursorControlBadge.PAUSED, paused.controlBadge)

        val resumed = MissionControlStateReducer.applyResume(paused)
        assertFalse(resumed.isPaused)
        assertEquals(CursorControlBadge.VENOM_ACTIVE, resumed.controlBadge)

        val collapsed = MissionControlStateReducer.toggleCollapse(resumed)
        assertTrue(collapsed.collapsed)

        val stopped = MissionControlStateReducer.applyStop(collapsed)
        assertFalse(stopped.visible)
        assertEquals(CursorControlBadge.IDLE, stopped.controlBadge)
    }

    @Test
    fun emergencyStopSensitiveScreensRiskyActionsAndFreePlanGateStayStrictlyLocked() = runBlocking {
        assertTrue(CursorPathPlanner.isEmergencyStopCommand("Ruko"))
        assertTrue(CursorPathPlanner.isEmergencyStopCommand("Stop"))
        assertTrue(CursorPathPlanner.isEmergencyStopCommand("Venom ruk jao"))
        assertFalse(CursorPathPlanner.isEmergencyStopCommand("YouTube par song play karo"))

        assertNotNull(CursorPathPlanner.detectSensitiveScreenReason("com.google.android.apps.nbu.paisa.user"))
        assertNotNull(CursorPathPlanner.detectSensitiveScreenReason(null, "Please enter OTP to continue"))
        assertNotNull(CursorPathPlanner.detectSensitiveScreenReason(null, null, isSecureWindow = true))

        listOf("Send WhatsApp", "Pay now", "Transfer funds", "Buy item", "Delete file", "Uninstall app", "Settings reset").forEach { label ->
            assertTrue("Risky action must require confirmation: $label", CursorPathPlanner.isRiskyAction(label))
        }

        val freeBlocked = CursorStepRunner.runPlan(
            steps = listOf(CursorActionStep(id = "p1", actionType = CursorActionType.TAP, label = "Open")),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = false,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.DISABLED_OR_LOCKED, freeBlocked.status)

        var warningFired: String? = null
        val sensitivePaused = CursorStepRunner.runPlan(
            steps = listOf(
                CursorActionStep(id = "sec1", actionType = CursorActionType.TAP, label = "UPI PIN", isSensitiveScreen = true, sensitiveReason = "PhonePe (UPI)")
            ),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onWarning = { warningFired = it },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.PAUSED_SENSITIVE, sensitivePaused.status)
        assertEquals("PhonePe (UPI)", warningFired)

        val confirmNeeded = CursorStepRunner.runPlan(
            steps = listOf(CursorActionStep(id = "r1", actionType = CursorActionType.TAP, label = "Delete photo", explicitlyConfirmed = false)),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.AWAITING_CONFIRMATION, confirmNeeded.status)
    }

    @Test
    fun universalCursorFirstRoutingEnforcesOnOffGateAcrossAllApps() {
        // ON when all gates pass
        assertEquals(
            CursorRouteDecision.USE_CURSOR,
            CursorUniversalTaskRouter.shouldUseUniversalCursor(
                masterEnabled = true,
                isPaidPlan = true,
                isAdmin = false,
                canDrawOverlay = true,
                isAccessibilityRunning = true,
                screenVisionEnabled = true,
                userManualOffLock = false
            )
        )
        // Admin also allowed even when not on paid plan
        assertEquals(
            CursorRouteDecision.USE_CURSOR,
            CursorUniversalTaskRouter.shouldUseUniversalCursor(
                masterEnabled = true,
                isPaidPlan = false,
                isAdmin = true,
                canDrawOverlay = true,
                isAccessibilityRunning = true,
                screenVisionEnabled = true,
                userManualOffLock = false
            )
        )
        // Safe fallback when ANY gate is OFF
        assertEquals(
            CursorRouteDecision.FALLBACK_EXISTING,
            CursorUniversalTaskRouter.shouldUseUniversalCursor(
                masterEnabled = false,
                isPaidPlan = true,
                isAdmin = true,
                canDrawOverlay = true,
                isAccessibilityRunning = true,
                screenVisionEnabled = true,
                userManualOffLock = false
            )
        )
        assertEquals(
            CursorRouteDecision.FALLBACK_EXISTING,
            CursorUniversalTaskRouter.shouldUseUniversalCursor(
                masterEnabled = true,
                isPaidPlan = true,
                isAdmin = false,
                canDrawOverlay = true,
                isAccessibilityRunning = true,
                screenVisionEnabled = false,
                userManualOffLock = false
            )
        )
        assertEquals(
            CursorRouteDecision.FALLBACK_EXISTING,
            CursorUniversalTaskRouter.shouldUseUniversalCursor(
                masterEnabled = true,
                isPaidPlan = false,
                isAdmin = false,
                canDrawOverlay = true,
                isAccessibilityRunning = true,
                screenVisionEnabled = true,
                userManualOffLock = false
            )
        )
    }

    @Test
    fun youtubeAndChromeUniversalPlansBuildOrderedCursorStepsAndSkipAds() {
        val ytPlay = CursorUniversalTaskRouter.buildYouTubePlan("play", "Arijit Singh Kesariya")
        assertEquals(3, ytPlay.size)
        assertEquals(CursorActionType.TAP, ytPlay[0].actionType)
        assertEquals(CursorActionType.TYPE_TEXT, ytPlay[1].actionType)
        assertTrue(ytPlay[1].submitAfterType)
        assertTrue(ytPlay[2].isFirstNonAdPick)

        val ytPause = CursorUniversalTaskRouter.buildYouTubePlan("pause")
        assertEquals(2, ytPause.size)
        assertTrue(ytPause[0].optionalWakeControls)
        assertEquals("pause video", ytPause[1].targetText)

        val ytResume = CursorUniversalTaskRouter.buildYouTubePlan("resume")
        assertEquals(2, ytResume.size)
        assertTrue(ytResume[0].optionalWakeControls)
        assertEquals("play video", ytResume[1].targetText)

        val ytSkip = CursorUniversalTaskRouter.buildYouTubePlan("skip_ad")
        assertEquals(1, ytSkip.size)
        assertEquals("skip ad", ytSkip[0].targetText)

        val chromePlan = CursorUniversalTaskRouter.buildWebSearchPlan("weather in Delhi")
        assertEquals(3, chromePlan.size)
        assertEquals(CursorActionType.TYPE_TEXT, chromePlan[1].actionType)
        assertTrue(chromePlan[1].submitAfterType)
        assertTrue(chromePlan[2].isFirstNonAdPick)

        // First non-ad picker skips Sponsored ad card and picks real video below it
        val cards = listOf(
            CursorUiNodeInfo(text = "Sponsored · Buy Headphones", isClickable = true, left = 20, top = 420, right = 1040, bottom = 780),
            CursorUiNodeInfo(text = "Kesariya Official Video", isClickable = true, left = 20, top = 820, right = 1040, bottom = 1220)
        )
        val picked = CursorUniversalTaskRouter.selectFirstNonAdNode(cards, 1080, 2400)
        assertNotNull(picked)
        assertEquals("Kesariya Official Video", picked!!.label)
        assertTrue(CursorUniversalTaskRouter.hasAdCountdownOrActive(listOf(CursorUiNodeInfo(text = "Skip in 5s"))))
    }

    @Test
    fun whatsappUiDraftTypesTextWithRiskyWordsAndStopsBeforeClickingSend() = runBlocking {
        // Draft contains "pay" and "send" — MUST still type draft, then STOP before clicking Send!
        val plan = CursorUniversalTaskRouter.buildWhatsAppUiDraftPlan(
            recipient = "Rahul",
            message = "I will pay you tomorrow and send receipt",
            confirmed = false
        )
        assertEquals(6, plan.size)
        val executedIds = mutableListOf<String>()
        val result = CursorStepRunner.runPlan(
            steps = plan,
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = { step ->
                executedIds += step.id
                VerifiedOutcomeType.VERIFIED_SUCCESS
            }
        )
        assertEquals(CursorTaskStatus.AWAITING_CONFIRMATION, result.status)
        assertEquals("Draft must be typed before stopping at Send", 5, result.stepsExecuted)
        assertTrue("Draft typing step must run even when text contains 'pay'/'send'", "wa_type_draft" in executedIds)
        assertFalse("Send button must NEVER be clicked silently", "wa_send_confirm_gate" in executedIds)
    }

    @Test
    fun turnTakingTouchShieldLifecycleEnforcesDetachPassThroughAndWatchdog() {
        val shield = CursorTurnTakingShieldController(watchdogTimeoutMs = 65_000L)
        assertEquals(CursorShieldState.DETACHED, shield.state)
        assertFalse(shield.isAttached())

        // Active task acquires blocking shield
        assertTrue(shield.acquire(nowMs = 1_000L))
        assertEquals(CursorShieldState.SHIELD_BLOCKING, shield.state)
        assertTrue(shield.isAttached())
        assertEquals(1, shield.attachCount)

        // During Venom's own dispatchGesture(), shield switches to pass-through so Android 15 routes gesture to app
        assertTrue(shield.beginGesturePassThrough())
        assertEquals(CursorShieldState.SHIELD_GESTURE_PASSTHROUGH, shield.state)
        assertTrue(shield.endGesturePassThrough())
        assertEquals(CursorShieldState.SHIELD_BLOCKING, shield.state)

        // Watchdog triggers at >= 65s so screen can NEVER stay stuck unclickable
        assertFalse(shield.shouldWatchdogRelease(nowMs = 65_999L))
        assertTrue(shield.shouldWatchdogRelease(nowMs = 66_000L))

        // Guaranteed detach on complete / error / cancel / "Ruko" / watchdog
        assertTrue(shield.release(nowMs = 66_000L))
        assertEquals(CursorShieldState.DETACHED, shield.state)
        assertFalse(shield.isAttached())
        assertEquals(1, shield.detachCount)

        // Calling beginGesturePassThrough when detached is safely a no-op
        assertFalse(shield.beginGesturePassThrough())
        assertEquals(CursorShieldState.DETACHED, shield.state)
    }

    @Test
    fun youtubeSearchMatchesEnglishHindiResourceIdsAndSkipsShortsAndAds() {
        val hindiSearchNodes = listOf(
            CursorUiNodeInfo(contentDescription = "खोजें", isClickable = true, left = 840, top = 80, right = 950, bottom = 190)
        )
        val hindiHit = CursorHybridTargetResolver.resolveTarget("search", hindiSearchNodes, 1080, 2400, "com.google.android.youtube")
        assertNotNull("Must match Hindi YouTube search icon 'खोजें'", hindiHit)
        assertEquals(895f, hindiHit!!.point.x, 0.5f)

        val resIdNodes = listOf(
            CursorUiNodeInfo(viewId = "com.google.android.youtube:id/menu_item_search", isClickable = true, left = 820, top = 90, right = 940, bottom = 200)
        )
        val idHit = CursorHybridTargetResolver.resolveTarget("search", resIdNodes, 1080, 2400, "com.google.android.youtube")
        assertNotNull("Must match YouTube resource ID menu_item_search", idHit)
        assertEquals(CursorTargetSource.UI_TREE, idHit!!.source)

        // Heuristic fallback when UI tree completely lacks search icon
        val heuristic = CursorHybridTargetResolver.resolveTarget("search", emptyList(), 1080, 2400, "com.google.android.youtube")
        assertNotNull(heuristic)
        assertEquals(CursorTargetSource.ICON_HEURISTIC, heuristic!!.source)

        // First non-ad video skips BOTH Shorts shelf and Sponsored ad cards
        val searchResults = listOf(
            CursorUiNodeInfo(text = "Sponsored · Sale 50% off", isClickable = true, left = 20, top = 400, right = 1040, bottom = 740),
            CursorUiNodeInfo(text = "Shorts · Funny Clip", isClickable = true, left = 20, top = 760, right = 1040, bottom = 1080),
            CursorUiNodeInfo(text = "Arijit Singh - Tum Hi Ho", isClickable = true, left = 20, top = 1100, right = 1040, bottom = 1520)
        )
        val firstReal = CursorUniversalTaskRouter.selectFirstNonAdNode(searchResults, 1080, 2400)
        assertNotNull(firstReal)
        assertEquals("Arijit Singh - Tum Hi Ho", firstReal!!.label)

        // Verify errorCodeHint and waitForResultsMs are wired for YouTube & Chrome plans
        val ytPlan = CursorUniversalTaskRouter.buildYouTubePlan("play", "Arijit Singh song")
        assertEquals("search_icon_not_found", ytPlan[0].errorCodeHint)
        assertEquals("search_input_not_focused", ytPlan[1].errorCodeHint)
        assertEquals(3_000L, ytPlan[2].waitForResultsMs)
        assertEquals("result_not_found", ytPlan[2].errorCodeHint)

        val chromePlan = CursorUniversalTaskRouter.buildWebSearchPlan("weather Delhi")
        assertEquals("search_icon_not_found", chromePlan[0].errorCodeHint)
        assertEquals(3_000L, chromePlan[2].waitForResultsMs)
    }

    @Test
    fun verifiedClickEnforcesShieldOrderingAndNeverFakesSuccessOnCancelledOrNoUiChange() = runBlocking {
        // 1) Shield pass-through happens BEFORE dispatchGesture() and restores in finally EVEN on exception
        val events = mutableListOf<String>()
        var caught = false
        try {
            CursorRealClickExecutor.executeVerifiedClick(
                targetLabel = "Search",
                x = 800f,
                y = 140f,
                enableShieldPassThrough = { events += "shield_passthrough_on" },
                restoreShield = { events += "shield_restored" },
                dispatchGestureAwait = {
                    events += "dispatch_gesture"
                    throw IllegalStateException("Simulated dispatch crash")
                },
                performActionClickFallback = { false },
                checkUiChanged = { false }
            )
        } catch (_: IllegalStateException) {
            caught = true
        }
        assertTrue(caught)
        assertEquals(listOf("shield_passthrough_on", "dispatch_gesture", "shield_restored"), events)

        // 2) onCancelled() with no working ACTION_CLICK fallback -> ok=false (NEVER fake success!)
        val cancelled = CursorRealClickExecutor.executeVerifiedClick(
            targetLabel = "Play",
            x = 500f,
            y = 1200f,
            enableShieldPassThrough = {},
            restoreShield = {},
            dispatchGestureAwait = { CursorGestureOutcome.CANCELLED },
            performActionClickFallback = { false },
            checkUiChanged = { false }
        )
        assertFalse(cancelled.ok)
        assertEquals("gesture_cancelled", cancelled.errorCode)
        assertTrue(cancelled.message.contains("VERIFIED_CLICK_FAILED"))

        // 3) COMPLETED + NO UI change -> triggers ACTION_CLICK fallback; if still no UI change -> ok=false (no_ui_change_verified)
        var fallbackCalls = 0
        val noChange = CursorRealClickExecutor.executeVerifiedClick(
            targetLabel = "Search",
            x = 850f,
            y = 150f,
            enableShieldPassThrough = {},
            restoreShield = {},
            dispatchGestureAwait = { CursorGestureOutcome.COMPLETED },
            performActionClickFallback = { fallbackCalls++; true },
            checkUiChanged = { false }
        )
        assertEquals(1, fallbackCalls)
        assertFalse(noChange.ok)
        assertTrue(noChange.actionClickFallbackUsed)
        assertEquals("no_ui_change_verified", noChange.errorCode)
        assertTrue(noChange.message.contains("VERIFIED_CLICK_FAILED"))

        // 4) COMPLETED + real UI change -> ok=true without needing fallback
        var unusedFallback = 0
        val realSuccess = CursorRealClickExecutor.executeVerifiedClick(
            targetLabel = "Search",
            x = 850f,
            y = 150f,
            enableShieldPassThrough = {},
            restoreShield = {},
            dispatchGestureAwait = { CursorGestureOutcome.COMPLETED },
            performActionClickFallback = { unusedFallback++; false },
            checkUiChanged = { true }
        )
        assertTrue(realSuccess.ok)
        assertFalse(realSuccess.actionClickFallbackUsed)
        assertEquals(0, unusedFallback)
        assertTrue(realSuccess.uiChanged)
    }
}
