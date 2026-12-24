package com.venomai.free.jarvishud

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.venomai.free.R
import com.venomai.free.data.model.ExactLocationCardState
import com.venomai.free.data.model.SearchSourceLink
import com.venomai.free.overlay.OverlayLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe WindowManager host for BOTH the cinematic full-screen JARVIS Holographic HUD V3
 * (with dynamic reactor docking & context-aware Spotlight panels) and compact floating HUD cards.
 * Uses Android 12+ optical backdrop blur when available and strictly real live system data.
 */
object JarvisHudOverlayController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var activeView: ComposeView? = null
    private var activeLifecycleOwner: OverlayLifecycleOwner? = null
    private var activeParams: WindowManager.LayoutParams? = null
    private var unlockPillView: ComposeView? = null
    private var unlockPillLifecycleOwner: OverlayLifecycleOwner? = null
    private var unlockPillParams: WindowManager.LayoutParams? = null
    private var autoFadeJob: Job? = null
    private val isAiSpeaking = java.util.concurrent.atomic.AtomicBoolean(false)
    private val isWorkActive = java.util.concurrent.atomic.AtomicBoolean(false)

    fun notifySpeechState(speaking: Boolean) {
        isAiSpeaking.set(speaking)
    }

    fun notifyWorkActive(active: Boolean) {
        isWorkActive.set(active)
    }

    fun updateDeepScanProgress(
        context: Context,
        event: com.venomai.free.guardian.DeepScanStageEvent,
        isAppInForeground: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val isDone = event.stage == com.venomai.free.guardian.DeepScanStage.COMPLETED
        isWorkActive.set(!isDone)
        // Immediately sync real hardware telemetry into HUD gauges so BAT/TEMP/RAM/DISK/NET/PING never stay '--'
        val report = if (isDone) com.venomai.free.guardian.DeepPhoneScannerEngine.lastReportFlow.value else null
        val liveHealth = report?.health ?: com.venomai.free.guardian.DeepPhoneScannerEngine.lastHealthFlow.value
        val prevPingHist = JarvisHudRepository.telemetryFlow.value.pingHistory
        if (liveHealth != null) {
            JarvisHudRepository.setTelemetry(
                JarvisHudLiveDataEngine.fromDeviceHealth(liveHealth, prevPingHist)
            )
        } else {
            refreshLiveData(appCtx, includeLocationAndWeather = false)
        }
        val curTel = JarvisHudRepository.telemetryFlow.value
        if (curTel.pingMs == null || curTel.batteryPct == null || System.currentTimeMillis() - curTel.updatedAtMs > 4_000L) {
            refreshLiveData(appCtx, includeLocationAndWeather = false)
        }
        val bodyText = if (report != null) {
            buildString {
                report.healthScore?.let { hs ->
                    appendLine("Health Score: ${hs.score}/100 (${hs.grade.label})")
                }
                appendLine("Files Scanned: ${report.totalFilesScanned} | Large: ${report.largeFiles.size} | APKs: ${report.leftoverApks.size}")
                append("Duplicates: ${report.duplicateGroups.size} groups (${com.venomai.free.guardian.DeepScanSelectionHelper.formatBytesHuman(report.totalWastedBytes)} wasted)")
            }
        } else {
            buildString {
                appendLine("Stage: ${event.stage.label} (${event.progressPct}%)")
                append(event.summary)
                if (event.metricsSnapshot.isNotBlank()) {
                    appendLine()
                    append(event.metricsSnapshot)
                }
            }
        }
        val card = JarvisHudCardData(
            id = "scan_live_active",
            type = JarvisHudCardType.SYSTEM_INFO,
            title = if (isDone) "Deep Phone Scan Complete" else "Deep Phone Scan • ${event.progressPct}%",
            subtitle = if (isDone) "REAL-TIME HEALTH REPORT • 100%" else "${event.stage.label.uppercase()} • ${event.progressPct}%",
            body = bodyText.take(460),
            timestampMs = System.currentTimeMillis()
        )
        JarvisHudRepository.setSpotlightOverride(JarvisHudCardType.SYSTEM_INFO)
        showCard(appCtx, card, isAppInForeground = isAppInForeground)
    }

    fun showDeepScanStarted(context: Context, isAppInForeground: Boolean = false) {
        val appCtx = context.applicationContext
        isWorkActive.set(true)
        val liveHealth = com.venomai.free.guardian.DeepPhoneScannerEngine.lastHealthFlow.value
        val prevPingHist = JarvisHudRepository.telemetryFlow.value.pingHistory
        if (liveHealth != null) {
            JarvisHudRepository.setTelemetry(
                JarvisHudLiveDataEngine.fromDeviceHealth(liveHealth, prevPingHist)
            )
        }
        refreshLiveData(appCtx, includeLocationAndWeather = false)
        val card = JarvisHudCardData(
            id = "scan_live_${System.currentTimeMillis()}",
            type = JarvisHudCardType.SYSTEM_INFO,
            title = "Deep Phone Scan",
            subtitle = "LIVE REAL-TIME SCAN RUNNING",
            body = "Scanning storage, junk, duplicates, and device health in real time...",
            timestampMs = System.currentTimeMillis()
        )
        JarvisHudRepository.setSpotlightOverride(JarvisHudCardType.SYSTEM_INFO)
        showCard(appCtx, card, isAppInForeground = isAppInForeground)
    }
    private var liveRefreshJob: Job? = null

    private val sessionToken = AtomicLong(0L)
    private val isPaidPlanFlow = MutableStateFlow(false)
    private val isFullScreenOverlayFlow = MutableStateFlow(false)
    private val isGhostPassThroughFlow = MutableStateFlow(false)
    private val floatingSizeFlow = MutableStateFlow(JarvisHudCardSize.MEDIUM)
    private var floatingPosX: Int = Int.MIN_VALUE
    private var floatingPosY: Int = Int.MIN_VALUE
    private var unlockPillPosX: Int = Int.MIN_VALUE
    private var unlockPillPosY: Int = Int.MIN_VALUE

    fun isGhostPassThroughEnabled(): Boolean = isGhostPassThroughFlow.value

    fun cycleFloatingSize(context: Context) {
        val appCtx = context.applicationContext
        floatingSizeFlow.value = floatingSizeFlow.value.next()
        mainHandler.post {
            val wm = windowManager ?: appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val view = activeView ?: return@post
            val params = activeParams ?: return@post
            if (isFullScreenOverlayFlow.value) return@post
            val mode = if (isMinimizedCapsuleFlow.value) JarvisHudDisplayMode.DYNAMIC_CAPSULE else JarvisHudRepository.configFlow.value.displayMode
            configureLayoutParams(params, fullScreen = false, mode = mode, context = appCtx)
            if (view.isAttachedToWindow) {
                runCatching { wm.updateViewLayout(view, params) }
            }
        }
    }

    fun dragFloatingBy(context: Context, dx: Float, dy: Float) {
        val appCtx = context.applicationContext
        mainHandler.post {
            val wm = windowManager ?: appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val view = activeView ?: return@post
            val params = activeParams ?: return@post
            if (isFullScreenOverlayFlow.value || !view.isAttachedToWindow) return@post
            val dm = appCtx.resources.displayMetrics
            val marginPx = (6 * dm.density).toInt()
            val topInsetPx = (24 * dm.density).toInt()
            val viewW = if (view.width > 0) view.width else params.width
            val viewH = if (view.height > 0) view.height else (160 * dm.density).toInt()
            val (clampedX, clampedY) = JarvisHudFloatingLayoutHelper.clampWindowPosition(
                x = params.x + dx.toInt(),
                y = params.y + dy.toInt(),
                viewWidthPx = viewW,
                viewHeightPx = viewH,
                screenWidthPx = dm.widthPixels,
                screenHeightPx = dm.heightPixels,
                marginPx = marginPx,
                topInsetPx = topInsetPx
            )
            params.x = clampedX
            params.y = clampedY
            floatingPosX = clampedX
            floatingPosY = clampedY
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    fun setGhostPassThrough(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        val ghostState = JarvisHudFloatingLayoutHelper.resolveGhostState(enabled)
        isGhostPassThroughFlow.value = ghostState.isGhostEnabled
        com.venomai.free.guardian.GameCoachVisionEngine.setGhostPassThrough(ghostState.isGhostEnabled)
        mainHandler.post {
            val wm = windowManager ?: appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val view = activeView
            val params = activeParams
            if (view != null && params != null) {
                if (!ghostState.mainCardTouchable) {
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                } else {
                    params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                }
                if (view.isAttachedToWindow) {
                    runCatching { wm.updateViewLayout(view, params) }
                }
            }
            if (ghostState.unlockPillVisible && activeView != null) {
                attachUnlockPillOnMain(appCtx, wm)
            } else {
                removeUnlockPillOnMain()
            }
        }
    }

    private fun attachUnlockPillOnMain(appCtx: Context, wm: WindowManager) {
        if (unlockPillView != null) return
        val dm = appCtx.resources.displayMetrics
        val density = dm.density
        val pillSizePx = (40 * density).toInt()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        // ALWAYS touchable (NO FLAG_NOT_TOUCHABLE!) so user can NEVER be locked out
        val params = WindowManager.LayoutParams(
            pillSizePx,
            pillSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val cardParams = activeParams
            val defaultX = if (cardParams != null) {
                (cardParams.x + cardParams.width - pillSizePx - (4 * density).toInt())
            } else {
                (dm.widthPixels - pillSizePx - (14 * density).toInt())
            }
            val defaultY = if (cardParams != null) {
                (cardParams.y - (8 * density).toInt())
            } else {
                (52 * density).toInt()
            }
            val (cx, cy) = JarvisHudFloatingLayoutHelper.clampWindowPosition(
                x = if (unlockPillPosX == Int.MIN_VALUE) defaultX else unlockPillPosX,
                y = if (unlockPillPosY == Int.MIN_VALUE) defaultY else unlockPillPosY,
                viewWidthPx = pillSizePx,
                viewHeightPx = pillSizePx,
                screenWidthPx = dm.widthPixels,
                screenHeightPx = dm.heightPixels,
                marginPx = (6 * density).toInt(),
                topInsetPx = (24 * density).toInt()
            )
            x = cx
            y = cy
            unlockPillPosX = cx
            unlockPillPosY = cy
        }

        val owner = OverlayLifecycleOwner()
        owner.attachCreate()
        val pillView = ComposeView(appCtx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xF0081326), Color(0xF01B1136))
                            )
                        )
                        .border(
                            width = 1.4.dp,
                            brush = Brush.linearGradient(listOf(Color(0xFF00E5FF), Color(0xFF9333FF))),
                            shape = CircleShape
                        )
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                dragUnlockPillBy(appCtx, dragAmount.x, dragAmount.y)
                            }
                        }
                        .clickable { setGhostPassThrough(appCtx, false) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_eye_off),
                        contentDescription = "Unlock HUD Touch",
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        runCatching {
            wm.addView(pillView, params)
            owner.startAndResume()
            unlockPillView = pillView
            unlockPillParams = params
            unlockPillLifecycleOwner = owner
        }.onFailure {
            owner.onDestroy()
        }
    }

    private fun dragUnlockPillBy(appCtx: Context, dx: Float, dy: Float) {
        mainHandler.post {
            val wm = windowManager ?: return@post
            val view = unlockPillView ?: return@post
            val params = unlockPillParams ?: return@post
            if (!view.isAttachedToWindow) return@post
            val dm = appCtx.resources.displayMetrics
            val (cx, cy) = JarvisHudFloatingLayoutHelper.clampWindowPosition(
                x = params.x + dx.toInt(),
                y = params.y + dy.toInt(),
                viewWidthPx = params.width,
                viewHeightPx = params.height,
                screenWidthPx = dm.widthPixels,
                screenHeightPx = dm.heightPixels,
                marginPx = (6 * dm.density).toInt(),
                topInsetPx = (24 * dm.density).toInt()
            )
            params.x = cx
            params.y = cy
            unlockPillPosX = cx
            unlockPillPosY = cy
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    private fun removeUnlockPillOnMain() {
        val view = unlockPillView
        val owner = unlockPillLifecycleOwner
        val wm = windowManager
        unlockPillView = null
        unlockPillParams = null
        unlockPillLifecycleOwner = null
        if (view != null) {
            runCatching { wm?.removeViewImmediate(view) }
                .onFailure { runCatching { wm?.removeView(view) } }
            owner?.onDestroy()
        }
    }
    private val isMinimizedCapsuleFlow = MutableStateFlow(false)
    private val _fadeProgressFlow = MutableStateFlow(1f)
    val fadeProgressFlow: StateFlow<Float> = _fadeProgressFlow.asStateFlow()

    @Volatile
    private var currentVoiceLevel: Float = 0.16f

    fun getCurrentVoiceLevel(): Float = currentVoiceLevel

    @Volatile
    private var isThermalPaused: Boolean = false

    @Volatile
    private var lastAiPushMs: Long = 0L

    @Volatile
    private var onMicPortalAction: (() -> Unit)? = null

    fun setMicPortalCallback(callback: (() -> Unit)?) {
        onMicPortalAction = callback
    }

    fun canDrawOverlay(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(context) else true

    private fun isDeviceLocked(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked
    }

    fun setPaidPlan(isPaid: Boolean) {
        isPaidPlanFlow.value = isPaid
    }

    fun setThermalWarningActive(active: Boolean) {
        isThermalPaused = active
        if (active && JarvisHudRepository.configFlow.value.pauseOnThermalWarning) {
            dismiss("thermal_pause")
        }
    }

    fun updateVoiceLevel(level: Float) {
        currentVoiceLevel = level.coerceIn(0.06f, 1f)
    }

    fun updatePhase(phase: JarvisAssistantPhase) {
        JarvisHudRepository.setAssistantPhase(phase)
        if (phase != JarvisAssistantPhase.IDLE && phase != JarvisAssistantPhase.ERROR) {
            // Never auto-dismiss mid-conversation
            autoFadeJob?.cancel()
            _fadeProgressFlow.value = 1f
        }
    }

    /**
     * Triggers an on-demand real telemetry/GPS/weather/notification refresh on IO threads.
     */
    fun refreshLiveData(context: Context, includeLocationAndWeather: Boolean = true) {
        val appCtx = context.applicationContext
        JarvisHudRepository.init(appCtx)
        scope.launch(Dispatchers.IO) {
            val prevPingHist = JarvisHudRepository.telemetryFlow.value.pingHistory
            val baseTel = JarvisHudLiveDataEngine.readSystemTelemetry(appCtx, prevPingHist)
            JarvisHudRepository.setTelemetry(baseTel)
            JarvisHudRepository.setComm(JarvisHudLiveDataEngine.readLatestSafeNotification(appCtx))

            val ping = JarvisHudLiveDataEngine.measurePingMs()
            JarvisHudRepository.setTelemetry(
                JarvisHudLiveDataEngine.readSystemTelemetry(appCtx, prevPingHist, ping)
            )

            if (includeLocationAndWeather) {
                val loc = JarvisHudRepository.locationFlow.value
                    ?: JarvisHudLiveDataEngine.resolveLiveLocationIfPermitted(appCtx)?.also {
                        JarvisHudRepository.setLocation(it)
                    }
                val lat = loc?.latitude
                val lon = loc?.longitude
                if (lat != null && lon != null) {
                    val lastWeather = JarvisHudRepository.weatherFlow.value
                    val stale = System.currentTimeMillis() - lastWeather.updatedAtMs > 10 * 60_000L
                    if (!lastWeather.hasLiveData || stale) {
                        val label = loc.city.ifBlank { loc.village }.ifBlank { loc.formattedLocation }
                        JarvisHudLiveDataEngine.fetchLiveWeather(lat, lon, label)?.let { w ->
                            JarvisHudRepository.setWeather(w)
                        }
                    }
                } else {
                    JarvisHudRepository.setWeather(
                        JarvisHudRepository.weatherFlow.value.copy(
                            statusText = if (JarvisHudLiveDataEngine.hasLocationPermission(appCtx)) "Awaiting GPS" else "Grant Location"
                        )
                    )
                }
            }
        }
    }

    /**
     * Launches the full-screen cinematic JARVIS HUD V3 over the current screen.
     */
    fun launchFullScreenHud(context: Context, spotlight: JarvisHudCardType? = null) {
        val appCtx = context.applicationContext
        JarvisHudRepository.init(appCtx)
        if (!canDrawOverlay(appCtx) || isDeviceLocked(appCtx)) return
        if (spotlight != null) {
            JarvisHudRepository.setSpotlightOverride(spotlight)
        }
        isFullScreenOverlayFlow.value = true
        isMinimizedCapsuleFlow.value = false
        val token = sessionToken.incrementAndGet()
        autoFadeJob?.cancel()
        _fadeProgressFlow.value = 1f
        startLiveRefreshLoop(appCtx, token)
        attachOrUpdateWindow(appCtx, token, fullScreen = true, mode = JarvisHudDisplayMode.FULL_SCREEN_JARVIS)
    }

    /**
     * Real live web-image search preview for JARVIS HUD Studio tester & Spotlight demo.
     * Queries official Wikipedia MediaWiki search+pageimages API (zero fabricated data/URLs).
     */
    fun triggerLiveWebSearchPreview(
        context: Context,
        query: String,
        launchFullOverlay: Boolean = false,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        val clean = query.trim()
        if (clean.length < 2) {
            onResult?.invoke(false, "Enter a search topic first.")
            return
        }
        val appCtx = context.applicationContext
        JarvisHudRepository.init(appCtx)
        val placeholderId = "web_live_${System.currentTimeMillis()}"
        val loadingCard = JarvisHudCardData(
            id = placeholderId,
            type = JarvisHudCardType.WEB_SEARCH,
            title = clean,
            subtitle = "RESOLVING LIVE SOURCE...",
            body = "Fetching verified summary & real source image...",
            isResolvingMedia = true,
            isLiveIndicator = true
        )
        JarvisHudRepository.setWebIntel(loadingCard)
        JarvisHudRepository.setActiveCard(loadingCard)
        JarvisHudRepository.setSpotlightOverride(JarvisHudCardType.WEB_SEARCH)
        if (launchFullOverlay && canDrawOverlay(appCtx) && !isDeviceLocked(appCtx)) {
            if (JarvisHudRepository.configFlow.value.displayMode == JarvisHudDisplayMode.FULL_SCREEN_JARVIS) {
                launchFullScreenHud(appCtx, spotlight = JarvisHudCardType.WEB_SEARCH)
            } else {
                showCard(appCtx, loadingCard, isAppInForeground = true)
            }
        }
        scope.launch(Dispatchers.IO) {
            val resolved = JarvisHudLiveDataEngine.resolveLiveWebCard(clean)
            if (resolved != null) {
                JarvisHudRepository.setWebIntel(resolved)
                if (JarvisHudRepository.activeCardFlow.value?.id == placeholderId) {
                    JarvisHudRepository.setActiveCard(resolved)
                }
                mainHandler.post {
                    val imgTag = if (resolved.imageUrl.isNotBlank()) "with real source image" else "text only (no image available)"
                    onResult?.invoke(true, "Loaded \"${resolved.title}\" ($imgTag).")
                }
            } else {
                val failed = loadingCard.copy(
                    subtitle = "NO MATCH FOUND",
                    body = "No live encyclopedia/image result found for \"$clean\". Try another topic.",
                    isResolvingMedia = false,
                    isError = true
                )
                JarvisHudRepository.setWebIntel(failed)
                if (JarvisHudRepository.activeCardFlow.value?.id == placeholderId) {
                    JarvisHudRepository.setActiveCard(failed)
                }
                mainHandler.post {
                    onResult?.invoke(false, "No verified result found for \"$clean\".")
                }
            }
        }
    }

    fun showFromAiResponse(
        context: Context,
        text: String,
        isAppInForeground: Boolean = false,
        forceImmediate: Boolean = false
    ) {
        // STRICT V5 3-TRIGGER LOCK: Never open floating HUD on normal conversation replies.
        return
        @Suppress("UNREACHABLE_CODE")
        val now = System.currentTimeMillis()
        if (!forceImmediate && now - lastAiPushMs < 380L) return
        val card = JarvisHudCardClassifier.fromAiResponse(text) ?: return
        lastAiPushMs = now
        // Do not hijack a fresh WEB/LOCATION/SYSTEM/WEATHER spotlight with chatter text
        val cur = JarvisHudRepository.activeCardFlow.value
        val curIsRich = cur != null && cur.type in setOf(
            JarvisHudCardType.WEB_SEARCH,
            JarvisHudCardType.LOCATION,
            JarvisHudCardType.SYSTEM_INFO,
            JarvisHudCardType.WEATHER
        ) && (now - cur.timestampMs) < 12_000L
        if (curIsRich && !forceImmediate) return
        showCard(context, card, isAppInForeground = isAppInForeground)
    }

    fun showFromWebGrounding(
        context: Context,
        searchQueries: List<String>,
        sources: List<SearchSourceLink>,
        summaryText: String = "",
        isAppInForeground: Boolean = false
    ) {
        val baseCard = JarvisHudCardClassifier.fromWebGrounding(searchQueries, sources, summaryText) ?: return
        val card = baseCard.copy(isResolvingMedia = true)
        JarvisHudRepository.setSpotlightOverride(JarvisHudCardType.WEB_SEARCH)
        JarvisHudRepository.setWebIntel(card)
        showCard(context, card, isAppInForeground = isAppInForeground)
        resolveAndAttachMediaAsync(card.id, card.title, sources)
    }

    private fun resolveAndAttachMediaAsync(
        cardId: String,
        query: String,
        sources: List<SearchSourceLink>
    ) {
        scope.launch(Dispatchers.IO) {
            isWorkActive.set(true)
            val media = try {
                JarvisHudLiveDataEngine.resolveWebIntelMedia(query, sources)
            } finally {
                isWorkActive.set(false)
            }

            fun applyMedia(existing: JarvisHudCardData): JarvisHudCardData {
                val upgradedSources = if (media.resolvedUrl.isNotBlank() && media.resolvedDomain.isNotBlank()) {
                    val replaced = existing.sources.mapIndexed { idx, s ->
                        if (idx == 0 && JarvisHudCardClassifier.extractDomain(s.url) == "vertexaisearch.cloud.google.com") {
                            SearchSourceLink(title = media.resolvedDomain, url = media.resolvedUrl)
                        } else {
                            s
                        }
                    }
                    if (replaced.isEmpty()) listOf(SearchSourceLink(media.resolvedDomain, media.resolvedUrl)) else replaced
                } else {
                    existing.sources
                }
                val upgradedPrimary = if (
                    media.resolvedUrl.isNotBlank() &&
                    (existing.primaryUrl.isBlank() || JarvisHudCardClassifier.extractDomain(existing.primaryUrl) == "vertexaisearch.cloud.google.com")
                ) {
                    media.resolvedUrl
                } else {
                    existing.primaryUrl
                }
                val upgradedSubtitle = if (media.resolvedDomain.isNotBlank()) {
                    "SOURCE: ${media.resolvedDomain.uppercase()}"
                } else {
                    existing.subtitle
                }
                val upgradedBody = if (existing.body.length < 40 && media.resolvedSummary.isNotBlank()) {
                    media.resolvedSummary.take(360)
                } else {
                    existing.body
                }
                val mergedImages = if (media.imageUrls.isNotEmpty()) media.imageUrls else listOfNotNull(media.imageUrl.takeIf { it.isNotBlank() })
                val mergedImgSources = if (media.imageSourceUrls.size == mergedImages.size) {
                    media.imageSourceUrls
                } else {
                    List(mergedImages.size) { upgradedPrimary }
                }
                return existing.copy(
                    imageUrl = mergedImages.firstOrNull() ?: media.imageUrl.ifBlank { existing.imageUrl },
                    imageUrls = mergedImages.ifEmpty { existing.imageUrls },
                    imageSourceUrls = mergedImgSources.ifEmpty { existing.imageSourceUrls },
                    sources = upgradedSources,
                    primaryUrl = upgradedPrimary,
                    subtitle = upgradedSubtitle,
                    body = upgradedBody,
                    isResolvingMedia = false
                )
            }

            val curWeb = JarvisHudRepository.webIntelFlow.value
            if (curWeb?.id == cardId) {
                JarvisHudRepository.setWebIntel(applyMedia(curWeb))
            }
            val curActive = JarvisHudRepository.activeCardFlow.value
            if (curActive?.id == cardId) {
                JarvisHudRepository.setActiveCard(applyMedia(curActive))
            }
        }
    }

    fun showFromLocation(
        context: Context,
        location: ExactLocationCardState,
        isAppInForeground: Boolean = false
    ) {
        JarvisHudRepository.setSpotlightOverride(null)
        JarvisHudRepository.setLocation(location)
        val card = JarvisHudCardClassifier.fromLocationCard(location)
        showCard(context, card, isAppInForeground = isAppInForeground)
        val lat = location.latitude
        val lon = location.longitude
        if (lat != null && lon != null) {
            scope.launch(Dispatchers.IO) {
                val label = location.city.ifBlank { location.village }.ifBlank { location.formattedLocation }
                JarvisHudLiveDataEngine.fetchLiveWeather(lat, lon, label)?.let { w ->
                    JarvisHudRepository.setWeather(w)
                }
            }
        }
    }

    fun showFromToolResult(
        context: Context,
        toolName: String,
        args: Map<String, String>,
        responseText: String,
        chatNotice: String,
        isError: Boolean,
        isAppInForeground: Boolean = false
    ) {
        // STRICT V5 3-TRIGGER LOCK: Only deep_phone_scan, web_search_tool, and get_exact_location may open HUD.
        if (!JarvisHudV5Policy.isStrictV5Tool(toolName)) return

        val cleanTool = toolName.trim().lowercase()
        val baseCard = JarvisHudCardClassifier.fromToolResult(
            toolName = toolName,
            args = args,
            responseText = responseText,
            chatNotice = chatNotice,
            isError = isError
        ) ?: when (cleanTool) {
            "deep_phone_scan" -> {
                val summaryLines = responseText.lines().map { it.trim() }.filter { it.isNotBlank() }.take(6)
                JarvisHudCardData(
                    id = "scan_${System.currentTimeMillis()}",
                    type = JarvisHudCardType.SYSTEM_INFO,
                    title = "Deep Phone Scan Report",
                    subtitle = if (isError) "SCAN WARNING" else "REAL-TIME HEALTH CHECK",
                    body = summaryLines.joinToString("\n").take(460).ifBlank { chatNotice.ifBlank { "Deep scan completed." } },
                    timestampMs = System.currentTimeMillis()
                )
            }
            "web_search_tool" -> {
                val q = args["query"].orEmpty().ifBlank { chatNotice.ifBlank { "Web Search" } }
                val cleaned = JarvisHudV5Policy.cleanWebSummaryForHud(responseText)
                val bodyText = buildString {
                    if (cleaned.headline.isNotBlank()) append(cleaned.headline)
                    cleaned.bullets.forEach { b ->
                        if (isNotEmpty()) append("\n• ") else append("• ")
                        append(b)
                    }
                }.ifBlank { responseText.take(420) }
                JarvisHudCardData(
                    id = "web_${System.currentTimeMillis()}",
                    type = JarvisHudCardType.WEB_SEARCH,
                    title = q.take(80),
                    subtitle = "WEB SEARCH RESULTS",
                    body = bodyText,
                    isResolvingMedia = true,
                    timestampMs = System.currentTimeMillis()
                )
            }
            else -> return
        }
        val card = if (baseCard.type == JarvisHudCardType.WEB_SEARCH) {
            baseCard.copy(isResolvingMedia = true)
        } else {
            baseCard
        }
        JarvisHudRepository.setSpotlightOverride(card.type)
        if (card.type == JarvisHudCardType.WEB_SEARCH) {
            JarvisHudRepository.setWebIntel(card)
            resolveAndAttachMediaAsync(card.id, card.title, card.sources)
        }
        if (card.type == JarvisHudCardType.SYSTEM_INFO) {
            val scanRunning = com.venomai.free.guardian.DeepPhoneScannerEngine.progressFlow.value.isRunning
            isWorkActive.set(scanRunning)
            scope.launch(Dispatchers.IO) {
                val hist = JarvisHudRepository.telemetryFlow.value.pingHistory
                val ping = JarvisHudLiveDataEngine.measurePingMs()
                JarvisHudRepository.setTelemetry(
                    JarvisHudLiveDataEngine.readSystemTelemetry(context.applicationContext, hist, ping)
                )
            }
        }
        showCard(context, card, isAppInForeground = isAppInForeground)
    }

    fun showCard(
        context: Context,
        card: JarvisHudCardData,
        isAppInForeground: Boolean = false
    ) {
        val appCtx = context.applicationContext
        JarvisHudRepository.init(appCtx)
        val cfg = JarvisHudRepository.configFlow.value
        if (!cfg.hudEnabled) return
        // Final strict V5 3-trigger gate: only WEB_SEARCH, LOCATION, and SYSTEM_INFO (Deep Phone Scan)
        val allowedV5Types = setOf(
            JarvisHudCardType.WEB_SEARCH,
            JarvisHudCardType.LOCATION,
            JarvisHudCardType.SYSTEM_INFO
        )
        if (card.type !in allowedV5Types) return
        // Strict V5 Guarantee: Deep Phone Scan, Web Search & Exact Location ALWAYS display when HUD is ON.
        if (cfg.pauseOnThermalWarning && isThermalPaused) return
        // Strict V5 Wake Word guarantee: overlay permission + hudEnabled suffices for the 3 locked triggers
        if (!canDrawOverlay(appCtx) || isDeviceLocked(appCtx)) return

        val cur = JarvisHudRepository.activeCardFlow.value
        if (cur?.isPinned == true && card.type == JarvisHudCardType.AI_RESPONSE) return

        JarvisHudRepository.setActiveCard(card)
        val useFullScreen = cfg.displayMode == JarvisHudDisplayMode.FULL_SCREEN_JARVIS && !isMinimizedCapsuleFlow.value
        isFullScreenOverlayFlow.value = useFullScreen

        val token = sessionToken.incrementAndGet()
        if (useFullScreen) {
            autoFadeJob?.cancel()
            _fadeProgressFlow.value = 1f
            startLiveRefreshLoop(appCtx, token)
        } else {
            restartAutoFadeTimer(token, card, cfg)
        }
        val effectiveMode = if (isMinimizedCapsuleFlow.value) JarvisHudDisplayMode.DYNAMIC_CAPSULE else cfg.displayMode
        attachOrUpdateWindow(appCtx, token, fullScreen = useFullScreen, mode = effectiveMode)
    }

    private fun attachOrUpdateWindow(
        appCtx: Context,
        token: Long,
        fullScreen: Boolean,
        mode: JarvisHudDisplayMode
    ) {
        mainHandler.post {
            if (sessionToken.get() != token) return@post
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val existing = activeView
            val existingParams = activeParams
            if (existing != null && existing.isAttachedToWindow && existingParams != null) {
                configureLayoutParams(existingParams, fullScreen, mode, appCtx)
                runCatching { wm.updateViewLayout(existing, existingParams) }
                return@post
            }

            cleanupViewsOnMain()

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val dm = appCtx.resources.displayMetrics
            val initialWidth = if (fullScreen) {
                WindowManager.LayoutParams.MATCH_PARENT
            } else {
                JarvisHudFloatingLayoutHelper.computeFloatingWidthPx(
                    screenWidthPx = dm.widthPixels,
                    size = floatingSizeFlow.value,
                    maxWidthPx = (480 * dm.density).toInt()
                )
            }
            val params = WindowManager.LayoutParams(
                initialWidth,
                if (fullScreen) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            configureLayoutParams(params, fullScreen, mode, appCtx)

            val owner = OverlayLifecycleOwner()
            owner.attachCreate()
            val composeView = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setContent {
                    JarvisHudOverlayHost(
                        isPaidPlanFlow = isPaidPlanFlow,
                        isFullScreenFlow = isFullScreenOverlayFlow,
                        isGhostFlow = isGhostPassThroughFlow,
                        floatingSizeFlow = floatingSizeFlow,
                        voiceLevelProvider = { currentVoiceLevel },
                        fadeProgressFlow = fadeProgressFlow,
                        onOpenUrl = { url -> openUrlSafe(appCtx, url) },
                        onMicPortalClick = { onMicPortalAction?.invoke() },
                        onDragBy = { dx, dy -> dragFloatingBy(appCtx, dx, dy) },
                        onCycleSize = { cycleFloatingSize(appCtx) },
                        onToggleGhost = { setGhostPassThrough(appCtx, !isGhostPassThroughFlow.value) },
                        onMinimize = {
                            // Runtime-only minimize: NEVER overwrite saved config.displayMode
                            isMinimizedCapsuleFlow.value = true
                            isFullScreenOverlayFlow.value = false
                            autoFadeJob?.cancel()
                            _fadeProgressFlow.value = 1f
                            val curCard = JarvisHudRepository.activeCardFlow.value
                                ?: JarvisHudCardClassifier.fromAiResponse("Venom AI HUD minimized — tap to expand.")
                            if (curCard != null) {
                                JarvisHudRepository.setActiveCard(curCard)
                                val tok = sessionToken.incrementAndGet()
                                attachOrUpdateWindow(appCtx, tok, fullScreen = false, mode = JarvisHudDisplayMode.DYNAMIC_CAPSULE)
                            }
                        },
                        onRestoreFullScreen = {
                            isMinimizedCapsuleFlow.value = false
                            if (JarvisHudRepository.configFlow.value.displayMode == JarvisHudDisplayMode.FULL_SCREEN_JARVIS) {
                                isFullScreenOverlayFlow.value = true
                                val tok = sessionToken.incrementAndGet()
                                autoFadeJob?.cancel()
                                _fadeProgressFlow.value = 1f
                                startLiveRefreshLoop(appCtx, tok)
                                attachOrUpdateWindow(appCtx, tok, fullScreen = true, mode = JarvisHudDisplayMode.FULL_SCREEN_JARVIS)
                            }
                        },
                        onTogglePin = {
                            JarvisHudRepository.togglePinActiveCard()
                            val updated = JarvisHudRepository.activeCardFlow.value
                            if (updated?.isPinned == true) {
                                autoFadeJob?.cancel()
                                _fadeProgressFlow.value = 1f
                            } else if (updated != null) {
                                restartAutoFadeTimer(sessionToken.get(), updated, JarvisHudRepository.configFlow.value)
                            }
                        },
                        onDismiss = { dismiss("user_close") }
                    )
                }
            }

            runCatching {
                wm.addView(composeView, params)
                owner.startAndResume()
                windowManager = wm
                activeView = composeView
                activeParams = params
                activeLifecycleOwner = owner
            }.onFailure {
                owner.onDestroy()
                cleanupViewsOnMain()
            }
        }
    }

    private fun configureLayoutParams(
        params: WindowManager.LayoutParams,
        fullScreen: Boolean,
        mode: JarvisHudDisplayMode,
        context: Context
    ) {
        val dm = context.resources.displayMetrics
        val density = dm.density
        // Always ensure outside touches pass straight through to underlying apps in floating mode
        params.flags = params.flags or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (isGhostPassThroughFlow.value) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }

        if (fullScreen && JarvisHudFloatingLayoutHelper.shouldUseFullScreenFlags(mode)) {
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = WindowManager.LayoutParams.MATCH_PARENT
            params.gravity = Gravity.TOP or Gravity.START
            params.x = 0
            params.y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.blurBehindRadius = 64
            }
        } else {
            // Strict click-through floating card: ZERO MATCH_PARENT, ZERO FLAG_BLUR_BEHIND, WRAP_CONTENT height
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                params.blurBehindRadius = 0
            }
            val effectiveSize = if (mode == JarvisHudDisplayMode.DYNAMIC_CAPSULE) {
                JarvisHudCardSize.SMALL
            } else {
                floatingSizeFlow.value
            }
            val widthPx = JarvisHudFloatingLayoutHelper.computeFloatingWidthPx(
                screenWidthPx = dm.widthPixels,
                size = effectiveSize,
                maxWidthPx = (480 * density).toInt()
            )
            params.width = widthPx
            params.gravity = Gravity.TOP or Gravity.START
            val defaultX = ((dm.widthPixels - widthPx) / 2).coerceAtLeast((8 * density).toInt())
            val defaultY = if (mode == JarvisHudDisplayMode.DYNAMIC_CAPSULE) {
                (38 * density).toInt()
            } else {
                (54 * density).toInt()
            }
            val targetX = if (floatingPosX == Int.MIN_VALUE) defaultX else floatingPosX
            val targetY = if (floatingPosY == Int.MIN_VALUE) defaultY else floatingPosY
            val (clampedX, clampedY) = JarvisHudFloatingLayoutHelper.clampWindowPosition(
                x = targetX,
                y = targetY,
                viewWidthPx = widthPx,
                viewHeightPx = (140 * density).toInt(),
                screenWidthPx = dm.widthPixels,
                screenHeightPx = dm.heightPixels,
                marginPx = (6 * density).toInt(),
                topInsetPx = (24 * density).toInt()
            )
            params.x = clampedX
            params.y = clampedY
            floatingPosX = clampedX
            floatingPosY = clampedY
        }
    }

    private fun startLiveRefreshLoop(appCtx: Context, token: Long) {
        liveRefreshJob?.cancel()
        liveRefreshJob = scope.launch {
            while (sessionToken.get() == token && isFullScreenOverlayFlow.value) {
                refreshLiveData(appCtx, includeLocationAndWeather = true)
                delay(15_000L)
            }
        }
    }

    private fun restartAutoFadeTimer(
        token: Long,
        card: JarvisHudCardData,
        cfg: JarvisHudConfig
    ) {
        autoFadeJob?.cancel()
        _fadeProgressFlow.value = 1f
        if (card.isPinned || cfg.autoFadeSeconds <= 0 || isWorkActive.get()) return
        val settleMs = JarvisHudV5Policy.SMART_DISMISS_SETTLE_MS
        val fadeMs = 1_200L
        autoFadeJob = scope.launch {
            var holdElapsed = 0L
            while (JarvisHudV5Policy.shouldHoldHudVisible(
                    isAiSpeaking = isAiSpeaking.get(),
                    isWorkActive = isWorkActive.get(),
                    holdElapsedMs = holdElapsed
                )
            ) {
                _fadeProgressFlow.value = 1f
                delay(150L)
                holdElapsed += 150L
            }
            // Brief settle beat after BOTH speech AND search/scan finish
            delay(settleMs)
            var fadeElapsed = 0L
            while (fadeElapsed < fadeMs) {
                if (isAiSpeaking.get() || isWorkActive.get()) {
                    _fadeProgressFlow.value = 1f
                    delay(150L)
                    holdElapsed += 150L
                    if (holdElapsed >= JarvisHudV5Policy.SMART_DISMISS_MAX_HOLD_MS) break
                    continue
                }
                _fadeProgressFlow.value = ((fadeMs - fadeElapsed).toFloat() / fadeMs.toFloat()).coerceIn(0f, 1f)
                delay(50L)
                fadeElapsed += 50L
            }
            dismiss("auto_fade_after_speech_and_work")
        
        }
    }

    fun dismiss(reason: String = "programmatic") {
        val token = sessionToken.incrementAndGet()
        autoFadeJob?.cancel()
        autoFadeJob = null
        liveRefreshJob?.cancel()
        liveRefreshJob = null
        isFullScreenOverlayFlow.value = false
        isMinimizedCapsuleFlow.value = false
        _fadeProgressFlow.value = 1f
        JarvisHudRepository.setActiveCard(null)
        mainHandler.post {
            if (sessionToken.get() != token) return@post
            cleanupViewsOnMain()
        }
    }

    private fun cleanupViewsOnMain() {
        removeUnlockPillOnMain()
        val view = activeView
        val owner = activeLifecycleOwner
        val wm = windowManager
        activeView = null
        activeParams = null
        activeLifecycleOwner = null
        windowManager = null
        if (view != null) {
            runCatching { wm?.removeViewImmediate(view) }
                .onFailure { runCatching { wm?.removeView(view) } }
            owner?.onDestroy()
        }
    }

    private fun openUrlSafe(context: Context, url: String) {
        val clean = url.trim()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true) && !clean.startsWith("geo:", true)) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

@Composable
private fun JarvisHudOverlayHost(
    isPaidPlanFlow: StateFlow<Boolean>,
    isFullScreenFlow: StateFlow<Boolean>,
    isGhostFlow: StateFlow<Boolean>,
    floatingSizeFlow: StateFlow<JarvisHudCardSize>,
    voiceLevelProvider: () -> Float,
    fadeProgressFlow: StateFlow<Float>,
    onOpenUrl: (String) -> Unit,
    onMicPortalClick: () -> Unit,
    onDragBy: (Float, Float) -> Unit,
    onCycleSize: () -> Unit,
    onToggleGhost: () -> Unit,
    onMinimize: () -> Unit,
    onRestoreFullScreen: () -> Unit,
    onTogglePin: () -> Unit,
    onDismiss: () -> Unit
) {
    val config by JarvisHudRepository.configFlow.collectAsState()
    val isPaid by isPaidPlanFlow.collectAsState()
    val isFullScreen by isFullScreenFlow.collectAsState()
    val isGhost by isGhostFlow.collectAsState()
    val floatingSize by floatingSizeFlow.collectAsState()
    val card by JarvisHudRepository.activeCardFlow.collectAsState()
    val webIntel by JarvisHudRepository.webIntelFlow.collectAsState()
    val location by JarvisHudRepository.locationFlow.collectAsState()
    val telemetry by JarvisHudRepository.telemetryFlow.collectAsState()
    val weather by JarvisHudRepository.weatherFlow.collectAsState()
    val phase by JarvisHudRepository.assistantPhaseFlow.collectAsState()
    val spotlightOverride by JarvisHudRepository.spotlightOverrideFlow.collectAsState()
    val fadeProgress by fadeProgressFlow.collectAsState()
    val theme = config.resolvedTheme(isPaid)

    if (isFullScreen) {
        JarvisFullScreenOverlayContent(
            config = config,
            theme = theme,
            phase = phase,
            webIntel = webIntel,
            activeCard = card,
            location = location,
            telemetry = telemetry,
            weather = weather,
            spotlightOverride = spotlightOverride,
            onSelectSpotlight = { JarvisHudRepository.setSpotlightOverride(it) },
            voiceLevelProvider = voiceLevelProvider,
            onOpenUrl = onOpenUrl,
            onMicPortalClick = onMicPortalClick,
            onMinimize = onMinimize,
            onDismiss = onDismiss,
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    val currentCard = card ?: webIntel ?: return
    var visible by remember(currentCard.id) { mutableStateOf(false) }
    LaunchedEffect(currentCard.id) { visible = true }

    Box(modifier = Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.94f, animationSpec = tween(220, easing = FastOutSlowInEasing))
        ) {
            JarvisFloatingHudCard(
                config = config,
                theme = theme,
                phase = phase,
                cardSize = floatingSize,
                isGhostPassThrough = isGhost,
                webIntel = webIntel,
                activeCard = currentCard,
                location = location,
                telemetry = telemetry,
                weather = weather,
                spotlightOverride = spotlightOverride,
                onSelectSpotlight = { JarvisHudRepository.setSpotlightOverride(it) },
                voiceLevelProvider = voiceLevelProvider,
                fadeProgressProvider = { fadeProgress },
                onDragBy = onDragBy,
                onCycleSize = onCycleSize,
                onToggleGhost = onToggleGhost,
                onMinimize = onMinimize,
                onTogglePin = onTogglePin,
                onOpenUrl = onOpenUrl,
                onDismiss = onDismiss
            )
        }
    }
}
