package com.venomai.free.data.wakeword

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.venomai.free.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.sin

enum class OverlayStage {
    SPEAKING_GREETING,
    LISTENING,
    THINKING,
    REPLYING,
    ERROR
}

data class VenomOverlayUiState(
    val stage: OverlayStage = OverlayStage.SPEAKING_GREETING,
    val statusText: String = "Connecting to Venom AI...",
    val transcriptText: String = "",
    val replyText: String = "",
    val voiceLevel: Float = 0.14f,
    val animate: Boolean = true
)

private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    fun onCreate() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        try {
            if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
            if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
        } finally {
            store.clear()
        }
    }
}

/**
 * Manages the single Venom AI Compose bottom sheet overlay via WindowManager
 * (TYPE_APPLICATION_OVERLAY, no Activity launch).
 */
object VenomOverlayController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var activeComposeView: ComposeView? = null
    private var activeLifecycleOwner: OverlayLifecycleOwner? = null
    private var onDismissedCallback: ((reason: String) -> Unit)? = null

    private val uiStateFlow = MutableStateFlow(VenomOverlayUiState())

    fun isShowing(): Boolean = activeComposeView != null

    fun canShowOverlay(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    fun show(
        context: Context,
        initialStatus: String = "Connecting to Venom AI...",
        animate: Boolean = true,
        @Suppress("UNUSED_PARAMETER") silenceTimeoutSec: Int = 8,
        onDismissed: (reason: String) -> Unit
    ): Boolean {
        if (!canShowOverlay(context)) return false
        onDismissedCallback = onDismissed
        uiStateFlow.value = VenomOverlayUiState(
            stage = OverlayStage.SPEAKING_GREETING,
            statusText = initialStatus,
            transcriptText = "",
            replyText = "",
            voiceLevel = 0.14f,
            animate = animate
        )

        mainHandler.post {
            if (activeComposeView != null) {
                return@post
            }
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm == null) {
                WakeWordDebugTracker.updateStage("S8", DebugStageState.FAIL, "WindowManager service unavailable")
                return@post
            }

            val owner = OverlayLifecycleOwner()
            owner.onCreate()

            val composeView = ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val state by uiStateFlow.collectAsState()
                    VenomWakeBottomSheet(
                        state = state,
                        onCloseClicked = { dismiss(reason = "manual_close") }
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
            }

            try {
                wm.addView(composeView, params)
                windowManager = wm
                activeComposeView = composeView
                activeLifecycleOwner = owner
                WakeWordDebugTracker.updateStage("S8", DebugStageState.OK, "WindowManager.addView succeeded")
            } catch (err: Throwable) {
                WakeWordDebugTracker.updateStage(
                    "S8",
                    DebugStageState.FAIL,
                    "WindowManager.addView failed: ${err.javaClass.simpleName}: ${err.message}"
                )
                owner.onDestroy()
                activeComposeView = null
                activeLifecycleOwner = null
            }
        }
        return true
    }

    fun updateStage(
        stage: OverlayStage,
        statusText: String,
        transcriptText: String? = null,
        replyText: String? = null
    ) {
        uiStateFlow.update { cur ->
            cur.copy(
                stage = stage,
                statusText = statusText,
                transcriptText = transcriptText ?: cur.transcriptText,
                replyText = replyText ?: cur.replyText
            )
        }
    }

    fun updateStatus(statusLabel: String) {
        uiStateFlow.update { it.copy(statusText = statusLabel) }
    }

    fun resetSilenceTimer() {
        // Silence timeout is managed by the active WakeWordForegroundService session.
    }

    fun updateAudioLevel(level: Float) {
        uiStateFlow.update { it.copy(voiceLevel = level.coerceIn(0.06f, 1f)) }
    }

    fun dismiss(reason: String = "programmatic") {
        mainHandler.post {
            val view = activeComposeView
            val owner = activeLifecycleOwner
            val wm = windowManager
            val cb = onDismissedCallback
            activeComposeView = null
            activeLifecycleOwner = null
            windowManager = null
            onDismissedCallback = null

            if (view != null) {
                runCatching { wm?.removeViewImmediate(view) }
                    .onFailure { runCatching { wm?.removeView(view) } }
                owner?.onDestroy()
                cb?.invoke(reason)
            }
        }
    }
}

@Composable
private fun VenomWakeBottomSheet(
    state: VenomOverlayUiState,
    onCloseClicked: () -> Unit
) {
    var visible by remember { mutableStateOf(!state.animate) }
    LaunchedEffect(Unit) {
        visible = true
    }

    val infiniteTransition = rememberInfiniteTransition(label = "venomOverlayWave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val idlePulse by infiniteTransition.animateFloat(
        initialValue = 0.93f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val orbScale by animateFloatAsState(
        targetValue = if (state.stage == OverlayStage.LISTENING || state.stage == OverlayStage.REPLYING || state.stage == OverlayStage.SPEAKING_GREETING) {
            1.0f + (state.voiceLevel * 0.42f)
        } else {
            idlePulse
        },
        animationSpec = tween(durationMillis = 110),
        label = "orbScale"
    )

    val accentColors = when (state.stage) {
        OverlayStage.LISTENING -> listOf(Color(0xFF34D399), Color(0xFF38BDF8), Color(0xFF8B5CF6))
        OverlayStage.REPLYING, OverlayStage.SPEAKING_GREETING -> listOf(Color(0xFF38BDF8), Color(0xFF8B5CF6), Color(0xFFEC4899))
        OverlayStage.THINKING -> listOf(Color(0xFFFBBF24), Color(0xFF38BDF8), Color(0xFF8B5CF6))
        OverlayStage.ERROR -> listOf(Color(0xFFFB7185), Color(0xFFE11D48), Color(0xFFF97316))
    }

    val stageTag = when (state.stage) {
        OverlayStage.SPEAKING_GREETING -> "GEMINI LIVE"
        OverlayStage.LISTENING -> "LISTENING"
        OverlayStage.THINKING -> "THINKING"
        OverlayStage.REPLYING -> "AI SPEAKING"
        OverlayStage.ERROR -> "ALERT"
    }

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
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 420.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .border(
                        width = 1.6.dp,
                        brush = Brush.horizontalGradient(accentColors),
                        shape = RoundedCornerShape(30.dp)
                    ),
                color = Color(0xF70A1022),
                shadowElevation = 18.dp,
                tonalElevation = 12.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Drag Handle
                    Box(
                        modifier = Modifier
                            .width(46.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x55CBD5E1))
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    // Header Row: Animated Venom Orb + Title/Status + Close Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(60.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .scale(orbScale)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            listOf(accentColors[0].copy(alpha = 0.42f), Color.Transparent)
                                        )
                                    )
                            )
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF0E1730))
                                    .border(1.5.dp, Brush.linearGradient(accentColors), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.venom_official_logo),
                                    contentDescription = "Venom AI",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Venom AI",
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accentColors[0].copy(alpha = 0.18f))
                                        .border(1.dp, accentColors[0].copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = stageTag,
                                        color = accentColors[0],
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = state.statusText,
                                color = Color(0xFFCBD5E1),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x2EFB7185))
                                .border(1.dp, Color(0x88FB7185), RoundedCornerShape(999.dp))
                                .clickable { onCloseClicked() }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "Band karo",
                                color = Color(0xFFFECDD3),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Dynamic 11-bar Live Audio Equalizer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0E162B))
                            .border(1.dp, Color(0x287B93FF), RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (i in 0 until 11) {
                            val centerFactor = 1f - (kotlin.math.abs(i - 5) * 0.12f)
                            val wave = (0.5f + 0.5f * sin(wavePhase + i * 0.65f))
                            val targetHeight = if (state.stage == OverlayStage.ERROR) {
                                6.dp
                            } else {
                                val amp = (state.voiceLevel * 24f * centerFactor) + (wave * 10f)
                                amp.coerceIn(6f, 30f).dp
                            }
                            val animHeight by animateDpAsState(
                                targetValue = targetHeight,
                                animationSpec = tween(durationMillis = 100),
                                label = "eqBar$i"
                            )
                            Box(
                                modifier = Modifier
                                    .width(5.dp)
                                    .height(animHeight)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(accentColors[0], accentColors[1])
                                        )
                                    )
                            )
                        }
                    }

                    // User Transcript Card
                    if (state.transcriptText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF131D36))
                                .border(1.dp, Color(0x3334D399), RoundedCornerShape(16.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "You: ${state.transcriptText}",
                                color = Color(0xFFE2E8F0),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Gemini AI Reply Card
                    if (state.replyText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp, max = 145.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF172340))
                                .border(1.dp, Color(0x557B93FF), RoundedCornerShape(16.dp))
                                .padding(12.dp)
                        ) {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                Text(
                                    text = state.replyText,
                                    color = Color(0xFFF1F5FF),
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    } else if (state.transcriptText.isBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Real Gemini Live AI • Speak naturally in Hindi or English",
                            color = Color(0xFF64748B),
                            fontSize = 11.5.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}
