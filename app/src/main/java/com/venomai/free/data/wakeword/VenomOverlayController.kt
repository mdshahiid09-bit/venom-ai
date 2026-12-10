package com.venomai.free.data.wakeword

import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.venomai.free.overlay.OverlayLifecycleOwner
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayActionCallbacks
import com.venomai.free.overlay.data.OverlayRenderParams
import com.venomai.free.overlay.data.OverlaySettingsRepository
import com.venomai.free.overlay.data.OverlayStyleRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sin

enum class OverlayStage {
    SPEAKING_GREETING,
    LISTENING,
    THINKING,
    REPLYING,
    ERROR
}

/**
 * Manages the single Venom AI Compose bottom sheet overlay via WindowManager
 * (TYPE_APPLICATION_OVERLAY, no Activity launch).
 *
 * Supports:
 * - Default "Venom Neon" + 10 Premium styles via OverlayStyleRegistry
 * - Full OverlayState sealed class (Listening, Processing, Speaking, Executing, Error, Idle)
 * - 60fps draw-phase voiceLevel reads (zero recomposition storms)
 * - Swipe-down drag handle dismiss
 * - Dynamic FLAG_NOT_FOCUSABLE toggle ONLY when Keyboard input mode is active
 * - Lock screen guard, rotation safety, and zero-leak cleanup
 */
object VenomOverlayController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var activeComposeView: ComposeView? = null
    private var activeLayoutParams: WindowManager.LayoutParams? = null
    private var activeLifecycleOwner: OverlayLifecycleOwner? = null
    private var onDismissedCallback: ((reason: String) -> Unit)? = null
    private var demoWaveJob: Job? = null

    private val _overlayStateFlow = MutableStateFlow<OverlayState>(OverlayState.Listening())
    val overlayStateFlow: StateFlow<OverlayState> = _overlayStateFlow.asStateFlow()

    @Volatile
    private var currentAudioLevel: Float = 0.14f

    private val isKeyboardModeFlow = MutableStateFlow(false)
    private val isDemoModeFlow = MutableStateFlow(false)
    private val overrideStyleIdFlow = MutableStateFlow<String?>(null)
    private val activeCallbacksFlow = MutableStateFlow(OverlayActionCallbacks())
    private val isOverlayActive = AtomicBoolean(false)
    private val overlaySessionToken = AtomicLong(0L)

    fun isShowing(): Boolean = isOverlayActive.get() || activeComposeView != null
    fun isKeyboardMode(): Boolean = isKeyboardModeFlow.value

    fun canShowOverlay(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    private fun isDeviceLocked(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked
    }

    fun showDemoPreview(
        context: Context,
        styleId: String,
        durationMs: Long = 0L
    ): Boolean {
        if (!canShowOverlay(context)) return false
        OverlaySettingsRepository.init(context)
        isDemoModeFlow.value = true
        overrideStyleIdFlow.value = styleId
        _overlayStateFlow.value = OverlayState.Listening(
            transcript = "",
            statusText = "Preview Mode…",
            mainText = "Speak now…"
        )
        activeCallbacksFlow.value = OverlayActionCallbacks(
            onDismiss = { reason -> dismiss(reason) },
            onStopSession = { dismiss("preview_stop") },
            onToggleKeyboard = { enabled -> setKeyboardMode(enabled) },
            onSubmitText = { txt ->
                _overlayStateFlow.value = OverlayState.Speaking(
                    transcript = txt,
                    replyText = "Demo preview: \"$txt\" received! Live Gemini replies appear here.",
                    statusText = "Venom AI (Demo)"
                )
            },
            onOpenSettings = { dismiss("preview_settings") },
            onToggleVoiceMode = {
                OverlaySettingsRepository.update(context) {
                    it.copy(continuousVoiceMode = !it.continuousVoiceMode)
                }
            },
            onRetry = {
                _overlayStateFlow.value = OverlayState.Listening(statusText = "Preview Mode…")
            }
        )

        val shown = showInternal(context, onDismissed = {})
        if (shown) {
            demoWaveJob?.cancel()
            demoWaveJob = controllerScope.launch {
                val start = System.currentTimeMillis()
                var t = 0f
                while (isShowing() && isDemoModeFlow.value) {
                    currentAudioLevel = (0.35f + 0.45f * (0.5f + 0.5f * sin(t))).coerceIn(0.1f, 0.95f)
                    t += 0.32f
                    if (durationMs > 0L && System.currentTimeMillis() - start >= durationMs) {
                        dismiss("preview_timeout")
                        break
                    }
                    delay(48L)
                }
            }
        }
        return shown
    }

    fun show(
        context: Context,
        initialStatus: String = "Connecting to Venom AI...",
        @Suppress("UNUSED_PARAMETER") animate: Boolean = true,
        @Suppress("UNUSED_PARAMETER") silenceTimeoutSec: Int = 8,
        callbacks: OverlayActionCallbacks? = null,
        onDismissed: (reason: String) -> Unit
    ): Boolean {
        if (!canShowOverlay(context)) return false
        OverlaySettingsRepository.init(context)
        val settings = OverlaySettingsRepository.settingsFlow.value
        if (isDeviceLocked(context) && !settings.showOnLockScreen) {
            WakeWordDebugTracker.log("OVERLAY", "Skipped overlay on lock screen (showOnLockScreen=false)")
            return false
        }

        demoWaveJob?.cancel()
        demoWaveJob = null
        isDemoModeFlow.value = false
        overrideStyleIdFlow.value = null
        isKeyboardModeFlow.value = false
        currentAudioLevel = 0.14f
        _overlayStateFlow.value = OverlayState.Listening(
            statusText = initialStatus,
            mainText = "Speak now…"
        )
        activeCallbacksFlow.value = callbacks ?: OverlayActionCallbacks(
            onDismiss = { reason -> dismiss(reason) },
            onStopSession = { dismiss("stop_button") },
            onToggleKeyboard = { enabled -> setKeyboardMode(enabled) }
        )

        return showInternal(context, onDismissed)
    }

    private fun showInternal(
        context: Context,
        onDismissed: (reason: String) -> Unit
    ): Boolean {
        val appCtx = context.applicationContext
        val token = overlaySessionToken.incrementAndGet()
        isOverlayActive.set(true)
        onDismissedCallback = onDismissed

        mainHandler.post {
            if (overlaySessionToken.get() != token) return@post
            // If a previous view is still attached, cleanly detach it without triggering old callback
            activeComposeView?.let { oldView ->
                runCatching { windowManager?.removeViewImmediate(oldView) }
                    .onFailure { runCatching { windowManager?.removeView(oldView) } }
                activeLifecycleOwner?.onDestroy()
                activeComposeView = null
                activeLayoutParams = null
                activeLifecycleOwner = null
            }
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm == null) {
                isOverlayActive.set(false)
                WakeWordDebugTracker.updateStage("S8", DebugStageState.FAIL, "WindowManager service unavailable")
                return@post
            }

            val owner = OverlayLifecycleOwner().apply { onCreate() }
            val composeView = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    VenomOverlayHost(
                        stateFlow = _overlayStateFlow,
                        isKeyboardModeFlow = isKeyboardModeFlow,
                        isDemoModeFlow = isDemoModeFlow,
                        overrideStyleIdFlow = overrideStyleIdFlow,
                        callbacksFlow = activeCallbacksFlow,
                        voiceLevelProvider = { currentAudioLevel },
                        onSwipeDismiss = { dismiss("swipe_down") }
                    )
                }
            }

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }

            try {
                wm.addView(composeView, params)
                windowManager = wm
                activeComposeView = composeView
                activeLayoutParams = params
                activeLifecycleOwner = owner
                if (OverlaySettingsRepository.activeStyleConfig().hapticEnabled) {
                    runCatching { composeView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
                }
                WakeWordDebugTracker.updateStage("S8", DebugStageState.OK, "WindowManager.addView succeeded")
            } catch (err: Throwable) {
                WakeWordDebugTracker.updateStage(
                    "S8",
                    DebugStageState.FAIL,
                    "WindowManager.addView failed: ${err.javaClass.simpleName}: ${err.message}"
                )
                owner.onDestroy()
                isOverlayActive.set(false)
                activeComposeView = null
                activeLayoutParams = null
                activeLifecycleOwner = null
            }
        }
        return true
    }

    fun setKeyboardMode(enabled: Boolean) {
        isKeyboardModeFlow.value = enabled
        mainHandler.post {
            val view = activeComposeView ?: return@post
            val params = activeLayoutParams ?: return@post
            val wm = windowManager ?: return@post
            params.flags = if (enabled) {
                (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv())
            } else {
                (params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            }
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    fun setCallbacks(callbacks: OverlayActionCallbacks) {
        activeCallbacksFlow.value = callbacks
    }

    fun setOverlayState(state: OverlayState) {
        _overlayStateFlow.value = state
    }

    fun updateStage(
        stage: OverlayStage,
        statusText: String,
        transcriptText: String? = null,
        replyText: String? = null
    ) {
        val prev = _overlayStateFlow.value
        val prevTranscript = when (prev) {
            is OverlayState.Listening -> prev.transcript
            is OverlayState.Processing -> prev.transcript
            is OverlayState.Speaking -> prev.transcript
            else -> ""
        }
        val prevReply = if (prev is OverlayState.Speaking) prev.replyText else ""
        val tx = transcriptText ?: prevTranscript
        val rp = replyText ?: prevReply

        _overlayStateFlow.value = when (stage) {
            OverlayStage.SPEAKING_GREETING, OverlayStage.REPLYING -> OverlayState.Speaking(
                transcript = tx,
                replyText = rp,
                statusText = statusText
            )
            OverlayStage.LISTENING -> OverlayState.Listening(
                transcript = tx,
                statusText = statusText,
                mainText = "Speak now…"
            )
            OverlayStage.THINKING -> OverlayState.Processing(
                transcript = tx,
                statusText = statusText
            )
            OverlayStage.ERROR -> OverlayState.Error(
                message = rp.ifBlank { statusText },
                canRetry = true
            )
        }
    }

    fun updateStatus(statusLabel: String) {
        when (val cur = _overlayStateFlow.value) {
            is OverlayState.Listening -> _overlayStateFlow.value = cur.copy(statusText = statusLabel)
            is OverlayState.Processing -> _overlayStateFlow.value = cur.copy(statusText = statusLabel)
            is OverlayState.Speaking -> _overlayStateFlow.value = cur.copy(statusText = statusLabel)
            is OverlayState.Executing -> _overlayStateFlow.value = cur.copy(statusText = statusLabel)
            else -> _overlayStateFlow.value = OverlayState.Listening(statusText = statusLabel)
        }
    }

    fun resetSilenceTimer() {
        // Silence timeout is managed by WakeWordForegroundService.
    }

    fun updateAudioLevel(level: Float) {
        currentAudioLevel = level.coerceIn(0.06f, 1f)
    }

    fun dismiss(reason: String = "programmatic") {
        val token = overlaySessionToken.incrementAndGet()
        isOverlayActive.set(false)
        demoWaveJob?.cancel()
        demoWaveJob = null
        isDemoModeFlow.value = false
        overrideStyleIdFlow.value = null
        isKeyboardModeFlow.value = false
        mainHandler.post {
            if (overlaySessionToken.get() != token) return@post
            val view = activeComposeView
            val owner = activeLifecycleOwner
            val wm = windowManager
            val cb = onDismissedCallback
            activeComposeView = null
            activeLayoutParams = null
            activeLifecycleOwner = null
            windowManager = null
            onDismissedCallback = null

            if (view != null) {
                runCatching { wm?.removeViewImmediate(view) }
                    .onFailure { runCatching { wm?.removeView(view) } }
                owner?.onDestroy()
            }
            cb?.invoke(reason)
        }
    }
}

@Composable
private fun VenomOverlayHost(
    stateFlow: StateFlow<OverlayState>,
    isKeyboardModeFlow: StateFlow<Boolean>,
    isDemoModeFlow: StateFlow<Boolean>,
    overrideStyleIdFlow: StateFlow<String?>,
    callbacksFlow: StateFlow<OverlayActionCallbacks>,
    voiceLevelProvider: () -> Float,
    onSwipeDismiss: () -> Unit
) {
    val state by stateFlow.collectAsState()
    val isKeyboard by isKeyboardModeFlow.collectAsState()
    val isDemo by isDemoModeFlow.collectAsState()
    val overrideId by overrideStyleIdFlow.collectAsState()
    val callbacks by callbacksFlow.collectAsState()
    val settings by OverlaySettingsRepository.settingsFlow.collectAsState()

    val style = OverlayStyleRegistry.getOrDefault(overrideId ?: settings.activeStyleId)
    val config = settings.configFor(style.id, style.defaultConfig)

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (config.backgroundDimEnabled) {
                        Modifier.background(Color(0x4D000000))
                    } else {
                        Modifier
                    }
                )
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .pointerInput(dismissThresholdPx) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragOffsetY > dismissThresholdPx) {
                                onSwipeDismiss()
                            } else {
                                dragOffsetY = 0f
                            }
                        },
                        onDragCancel = { dragOffsetY = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, dragOffsetY.roundToInt()) }
            ) {
                val renderParams = OverlayRenderParams(
                    state = state,
                    config = config,
                    voiceLevelProvider = voiceLevelProvider,
                    isKeyboardMode = isKeyboard,
                    isContinuousVoiceMode = settings.continuousVoiceMode,
                    isDemoMode = isDemo,
                    callbacks = callbacks
                )
                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    style.renderer(renderParams)
                }
            }
        }
    }
}
