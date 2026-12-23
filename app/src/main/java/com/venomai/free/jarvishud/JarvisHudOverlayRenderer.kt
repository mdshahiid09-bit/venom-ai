package com.venomai.free.jarvishud

import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.ExactLocationCardState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI

/**
 * Dynamic RPM rotation driver:
 * - IDLE: ~12 RPM
 * - PROCESSING / THINKING: ~54 RPM
 * - LISTENING / SPEAKING: modulated live by voice amplitude
 */
@Composable
private fun rememberDynamicReactorAngle(
    phase: JarvisAssistantPhase,
    voiceLevelProvider: () -> Float
): Float {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(phase) {
        var lastNs = System.nanoTime()
        while (true) {
            val now = System.nanoTime()
            val dtSec = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastNs = now
            val rpm = when (phase) {
                JarvisAssistantPhase.IDLE -> 12f
                JarvisAssistantPhase.PROCESSING, JarvisAssistantPhase.THINKING -> 54f
                JarvisAssistantPhase.LISTENING, JarvisAssistantPhase.SPEAKING -> 18f + voiceLevelProvider().coerceIn(0f, 1f) * 34f
                JarvisAssistantPhase.ERROR -> 8f
            }
            angle = (angle + rpm * 6f * dtSec) % 360f
            delay(16L)
        }
    }
    return angle
}

@Composable
private fun rememberHudOscillation(): Pair<Float, Float> {
    val inf = rememberInfiniteTransition(label = "jarvis_osc_v3")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val sweep by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    return pulse to sweep
}

@Composable
private fun rememberLiveClockPair(): Pair<String, String> {
    val context = LocalContext.current
    val is24h = remember(context) { DateFormat.is24HourFormat(context) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val timeFmt = remember(is24h) {
        SimpleDateFormat(if (is24h) "HH:mm:ss" else "hh:mm a", Locale.ENGLISH)
    }
    val dateFmt = remember { SimpleDateFormat("EEE, dd MMM", Locale.ENGLISH) }
    val dt = Date(nowMs)
    return timeFmt.format(dt) to dateFmt.format(dt).uppercase(Locale.ENGLISH)
}

/**
 * SCREEN 1 — CINEMATIC CONTEXT-AWARE JARVIS HOLOGRAPHIC HUD V3.
 * - Boot-up reticle choreography (`0 -> 700ms`).
 * - Deep smoked obsidian stage (#02060F, 0.90–0.96 alpha) — zero icon bleed.
 * - Dynamic Reactor docking: massive 248dp V-Reactor in CORE mode smoothly shrinks & docks to 76dp
 *   when a Spotlight panel activates (`WEB`, `RADAR`, `SYS`, `WX`, `AI_RESPONSE`).
 * - 16:9 real web source photo hero with shimmer scan while resolving; zero fabricated URLs.
 * - Thin monospace `CORE • WEB • RADAR • SYS • WX` context switch strip.
 * - Seamless full-width glow-halo mirror waveform at bottom (NO circular mic button).
 */
@Composable
fun JarvisFullScreenOverlayContent(
    config: JarvisHudConfig,
    theme: JarvisHudThemePreset,
    phase: JarvisAssistantPhase,
    webIntel: JarvisHudCardData?,
    activeCard: JarvisHudCardData?,
    location: ExactLocationCardState?,
    telemetry: JarvisTelemetrySnapshot,
    weather: JarvisWeatherSnapshot,
    spotlightOverride: JarvisHudCardType? = null,
    onSelectSpotlight: (JarvisHudCardType?) -> Unit = {},
    voiceLevelProvider: () -> Float,
    onOpenUrl: (String) -> Unit,
    onMicPortalClick: () -> Unit, // preserved signature — NO mic button rendered in V3
    onMinimize: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)
    val accent = Color(theme.accentHex)
    val glassColor = Color(theme.glassHex)
    val reactorAngle = rememberDynamicReactorAngle(phase, voiceLevelProvider)
    val (pulse, sweep) = rememberHudOscillation()
    val wavePhase = sweep * 2f * PI.toFloat() * 3f
    val (clockText, dateText) = rememberLiveClockPair()

    var bootTriggered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { bootTriggered = true }
    val bootAlpha by animateFloatAsState(
        targetValue = if (bootTriggered) 1f else 0f,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "boot_alpha"
    )

    // Decide what occupies center stage: null = pure majestic CORE V-Reactor
    val activeSpotlight: JarvisHudCardType? = when {
        spotlightOverride != null -> spotlightOverride
        activeCard != null -> when (activeCard.type) {
            JarvisHudCardType.WEB_SEARCH,
            JarvisHudCardType.LOCATION,
            JarvisHudCardType.SYSTEM_INFO,
            JarvisHudCardType.WEATHER,
            JarvisHudCardType.AI_RESPONSE,
            JarvisHudCardType.GENERIC_TOOL,
            JarvisHudCardType.MEDIA -> if (config.isCardTypeEnabled(activeCard.type)) activeCard.type else null
            else -> null
        }
        else -> null
    }

    val isCoreHero = activeSpotlight == null
    val reactorSize by animateDpAsState(
        targetValue = when {
            isCoreHero && config.arcReactorFxEnabled -> 244.dp
            isCoreHero -> 132.dp
            config.arcReactorFxEnabled -> 78.dp
            else -> 44.dp
        },
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "reactor_dock_size"
    )

    val backdropTop = Color(0xFF01040B).copy(alpha = 0.96f)
    val backdropMid = Color(0xFF040C1B).copy(alpha = 0.91f)
    val backdropBot = Color(0xFF01040A).copy(alpha = 0.96f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(bootAlpha)
            .background(Brush.verticalGradient(listOf(backdropTop, backdropMid, backdropBot)))
            .drawBehind {
                // Cinematic ambient cyan/violet radial depth pools
                drawCircle(
                    Brush.radialGradient(listOf(primary.copy(alpha = if (isCoreHero) 0.19f else 0.12f), Color.Transparent)),
                    radius = size.width * 0.78f,
                    center = Offset(size.width * 0.50f, size.height * (if (isCoreHero) 0.42f else 0.18f))
                )
                drawCircle(
                    Brush.radialGradient(listOf(secondary.copy(alpha = 0.15f), Color.Transparent)),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.85f, size.height * 0.78f)
                )
                // Ultra-thin Stark viewport framing corners
                val pad = 10.dp.toPx()
                val arm = 22.dp.toPx()
                val c = primary.copy(alpha = 0.52f)
                val sw = 1.4.dp.toPx()
                drawLine(c, Offset(pad, pad), Offset(pad + arm, pad), sw)
                drawLine(c, Offset(pad, pad), Offset(pad, pad + arm), sw)
                drawLine(c, Offset(size.width - pad, pad), Offset(size.width - pad - arm, pad), sw)
                drawLine(c, Offset(size.width - pad, pad), Offset(size.width - pad, pad + arm), sw)
                val c2 = secondary.copy(alpha = 0.48f)
                drawLine(c2, Offset(pad, size.height - pad), Offset(pad + arm, size.height - pad), sw)
                drawLine(c2, Offset(pad, size.height - pad), Offset(pad, size.height - pad - arm), sw)
                drawLine(c2, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - arm, size.height - pad), sw)
                drawLine(c2, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - arm), sw)
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // A. TOP MINIMALIST STATUS CAPSULE
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .jarvisGlassFrame(
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                        cutCornerDp = 20.dp,
                        drawBrackets = false
                    )
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (config.arcReactorFxEnabled) {
                    ArcReactorVEmblemCore(
                        size = 30.dp,
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        rotationAngleDeg = reactorAngle * 0.9f,
                        pulse = pulse,
                        showAzimuthDials = false,
                        showParticles = false,
                        voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.2f })
                    )
                } else {
                    LightweightReactorDot(size = 26.dp, primary = primary, secondary = secondary, pulse = pulse)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.width(84.dp)) {
                    Text(
                        text = "VENOM AI",
                        color = Color(0xFFF4F9FF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = phase.label,
                        color = accent,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                        maxLines = 1
                    )
                }
                DualChannelVoiceWaveform(
                    primary = primary,
                    secondary = secondary,
                    phase = wavePhase,
                    barCount = 20,
                    height = 22.dp,
                    voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.22f }),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = clockText,
                    color = accent.copy(alpha = 0.88f),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable { onMinimize() },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(11.dp)) {
                        drawLine(Color(0xFFC7DAEE), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 2.dp.toPx(), StrokeCap.Round)
                    }
                }
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_close), "Close HUD", tint = Color(0xFFC7DAEE), modifier = Modifier.size(14.dp))
                }
            }

            // B. DYNAMIC CENTER STAGE (CORE HERO <-> DOCKED REACTOR + SPOTLIGHT)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (isCoreHero) Arrangement.Center else Arrangement.Top
            ) {
                if (!isCoreHero) Spacer(Modifier.height(10.dp))

                // Smoothly docking 3D V-Reactor
                Box(contentAlignment = Alignment.Center) {
                    if (config.arcReactorFxEnabled) {
                        ArcReactorVEmblemCore(
                            size = reactorSize,
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            rotationAngleDeg = reactorAngle,
                            pulse = pulse,
                            showAzimuthDials = isCoreHero && config.scanlineAndBracketsEnabled,
                            showParticles = isCoreHero && config.particlesEnabled,
                            voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.22f })
                        )
                    } else {
                        LightweightReactorDot(size = reactorSize, primary = primary, secondary = secondary, pulse = pulse)
                    }
                }

                if (isCoreHero) {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = dateText,
                        color = accent.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    val heroStatus = buildString {
                        telemetry.batteryPct?.let { append("BAT $it%") }
                        telemetry.tempC?.let {
                            if (isNotEmpty()) append("  •  ")
                            append("${it.toInt()}°C")
                        }
                        telemetry.ramUsedPct?.let {
                            if (isNotEmpty()) append("  •  ")
                            append("RAM $it%")
                        }
                        telemetry.storageFreeGb?.let {
                            if (isNotEmpty()) append("  •  ")
                            append("${JarvisHudCardClassifier.formatGb(it)} FREE")
                        }
                    }.ifBlank { "TELEMETRY SYNCING..." }
                    Text(
                        text = heroStatus,
                        color = Color(0xFFD5E7FA),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val devLine = listOf(telemetry.deviceModel, telemetry.androidVersion, telemetry.networkLabel)
                        .filter { it.isNotBlank() }
                        .joinToString("  •  ")
                    if (devLine.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = devLine.uppercase(Locale.ENGLISH),
                            color = Color(0xFF7B98B7),
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    weather.tempC?.let { wt ->
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x66061326))
                                .border(0.8.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                                .clickable { onSelectSpotlight(JarvisHudCardType.WEATHER) }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HolographicWeatherRainGlyph(weather.kind, 18.dp, primary, secondary, wavePhase, isNight = weather.isNight)
                            Text(
                                text = "$wt°C • ${weather.conditionLabel}${location?.city?.takeIf { it.isNotBlank() }?.let { " • ${it.uppercase()}" } ?: ""}",
                                color = Color(0xFFE7F3FF),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    // Glowing vertical power-conduit line from docked Reactor into Spotlight panel
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .height(14.dp)
                            .background(Brush.verticalGradient(listOf(primary.copy(alpha = 0.85f), secondary.copy(alpha = 0.35f))))
                    )
                    AnimatedContent(
                        targetState = activeSpotlight,
                        transitionSpec = {
                            (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 14 }) togetherWith fadeOut(tween(180))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        label = "jarvis_spotlight_content"
                    ) { mode ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            when (mode) {
                                JarvisHudCardType.WEB_SEARCH -> {
                                    val webCard = activeCard?.takeIf { it.type == JarvisHudCardType.WEB_SEARCH } ?: webIntel
                                    WebIntelSpotlightPanel(
                                        card = webCard,
                                        primary = primary,
                                        secondary = secondary,
                                        accent = accent,
                                        glassColor = glassColor,
                                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                                        pulse = pulse,
                                        sweep = if (config.scanlineAndBracketsEnabled) sweep else -1f,
                                        onOpenUrl = onOpenUrl
                                    )
                                }
                                JarvisHudCardType.LOCATION -> {
                                    LocationRadarSpotlightPanel(
                                        location = location,
                                        primary = primary,
                                        secondary = secondary,
                                        accent = accent,
                                        glassColor = glassColor,
                                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                                        rotationDeg = reactorAngle * 0.48f,
                                        pulse = pulse,
                                        sweep = if (config.scanlineAndBracketsEnabled) sweep else -1f,
                                        onOpenUrl = onOpenUrl
                                    )
                                }
                                JarvisHudCardType.SYSTEM_INFO -> {
                                    SystemDiagnosticsSpotlightPanel(
                                        telemetry = telemetry,
                                        activeCard = activeCard?.takeIf { it.type == JarvisHudCardType.SYSTEM_INFO },
                                        primary = primary,
                                        secondary = secondary,
                                        accent = accent,
                                        glassColor = glassColor,
                                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                                        sweep = if (config.scanlineAndBracketsEnabled) sweep else -1f
                                    )
                                }
                                JarvisHudCardType.WEATHER -> {
                                    WeatherSpotlightPanel(
                                        weather = weather,
                                        locationLabel = location?.city?.ifBlank { location.formattedLocation }.orEmpty(),
                                        primary = primary,
                                        secondary = secondary,
                                        accent = accent,
                                        glassColor = glassColor,
                                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                                        wavePhase = wavePhase,
                                        sweep = if (config.scanlineAndBracketsEnabled) sweep else -1f
                                    )
                                }
                                else -> {
                                    ResponseSpotlightPanel(
                                        card = activeCard,
                                        primary = primary,
                                        secondary = secondary,
                                        accent = accent,
                                        glassColor = glassColor,
                                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                                        pulse = pulse,
                                        sweep = if (config.scanlineAndBracketsEnabled) sweep else -1f,
                                        onOpenUrl = onOpenUrl
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // C. THIN MONOSPACE CONTEXT SWITCH STRIP (CORE • WEB • RADAR • SYS • WX)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x88040D1C))
                    .border(0.8.dp, primary.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tabs = listOf(
                    null to "CORE",
                    JarvisHudCardType.WEB_SEARCH to "WEB",
                    JarvisHudCardType.LOCATION to "RADAR",
                    JarvisHudCardType.SYSTEM_INFO to "SYS",
                    JarvisHudCardType.WEATHER to "WX"
                )
                tabs.forEach { (typeKey, label) ->
                    val active = activeSpotlight == typeKey
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) primary.copy(alpha = 0.22f) else Color.Transparent)
                            .border(
                                width = if (active) 0.9.dp else 0.dp,
                                color = if (active) accent.copy(alpha = 0.78f) else Color.Transparent,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable { onSelectSpotlight(typeKey) }
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color(0xFFF4F9FF) else Color(0xFF7E9AB8),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // D. BOTTOM SEAMLESS FULL-WIDTH GLOW-HALO WAVEFORM (NO MIC BUTTON)
            MirrorGlowVoiceWaveform(
                primary = primary,
                secondary = secondary,
                phase = wavePhase,
                barCount = 46,
                height = 46.dp,
                voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.20f })
            )
            Text(
                text = phase.label,
                color = accent,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.4.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebIntelSpotlightPanel(
    card: JarvisHudCardData?,
    primary: Color,
    secondary: Color,
    accent: Color,
    glassColor: Color,
    glassOpacity: Float,
    pulse: Float,
    sweep: Float,
    onOpenUrl: (String) -> Unit,
    embedInsideCard: Boolean = false
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    var expanded by remember(card?.id) { mutableStateOf(false) }
    var lightboxOpen by remember(card?.id) { mutableStateOf(false) }
    var saveFeedback by remember(card?.id) { mutableStateOf("") }

    val imagePairs = remember(card?.id, card?.imageUrl, card?.imageUrls, card?.imageSourceUrls) {
        val rawPairs = buildList {
            if (card != null) {
                if (card.imageUrls.isNotEmpty()) {
                    card.imageUrls.forEachIndexed { idx, url ->
                        val src = card.imageSourceUrls.getOrElse(idx) { card.primaryUrl }
                        add(url to src)
                    }
                }
                if (card.imageUrl.isNotBlank()) {
                    add(card.imageUrl to card.primaryUrl)
                }
            }
        }
        JarvisHudLiveDataEngine.dedupeImagePairs(rawPairs, JarvisHudFloatingLayoutHelper.MAX_CAROUSEL_IMAGES)
    }
    var failedUrls by remember(card?.id) { mutableStateOf<Set<String>>(emptySet()) }
    val galleryUrls = remember(imagePairs, failedUrls) {
        imagePairs.map { it.first }.filterNot { it in failedUrls }
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { galleryUrls.size.coerceAtLeast(1) })
    val safeIndex = pagerState.currentPage.coerceIn(0, (galleryUrls.size - 1).coerceAtLeast(0))
    val activeSourceUrl = imagePairs.firstOrNull { it.first == galleryUrls.getOrNull(safeIndex) }?.second
        ?.ifBlank { card?.primaryUrl.orEmpty() }
        ?: card?.primaryUrl.orEmpty()
    val dotCount = JarvisHudFloatingLayoutHelper.dotIndicatorCount(galleryUrls.size)

    // Preload current + adjacent images into LRU bitmap map; prune dead URLs automatically
    var bitmapMap by remember(card?.id) { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    LaunchedEffect(galleryUrls, safeIndex) {
        val toLoad = listOfNotNull(
            galleryUrls.getOrNull(safeIndex),
            galleryUrls.getOrNull(safeIndex + 1),
            galleryUrls.getOrNull(safeIndex - 1)
        ).distinct()
        toLoad.forEach { url ->
            if (!bitmapMap.containsKey(url) && url !in failedUrls) {
                val loaded = JarvisHudLiveDataEngine.loadThumbnail(url)
                if (loaded != null) {
                    bitmapMap = bitmapMap + (url to loaded)
                } else {
                    failedUrls = failedUrls + url
                }
            }
        }
    }

    val activeBitmap = galleryUrls.getOrNull(safeIndex)?.let { bitmapMap[it] }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (embedInsideCard) {
                    Modifier
                } else {
                    Modifier.jarvisGlassFrame(
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = JarvisHudFloatingLayoutHelper.effectiveFloatingGlassOpacity(glassOpacity),
                        cutCornerDp = 16.dp,
                        drawBrackets = false,
                        scanSweep = -1f,
                        smokedObsidian = true
                    )
                }
            )
            .clickable { expanded = !expanded }
            .padding(horizontal = if (embedInsideCard) 4.dp else 12.dp, vertical = if (embedInsideCard) 4.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFFB300)))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (card?.isResolvingMedia == true) "FETCHING LIVE SOURCE..." else "WEB INTELLIGENCE",
                color = Color(0xFFFFB300),
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp,
                modifier = Modifier.weight(1f)
            )
            if (card != null && card.sources.isNotEmpty()) {
                Text(
                    text = "${card.sources.size} SRC",
                    color = accent,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // SWIPEABLE MULTI-IMAGE HERO CAROUSEL (100% opaque #04070E backing so zero icons bleed through)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(JarvisHudFloatingLayoutHelper.IMAGE_STAGE_OPAQUE_HEX))
                .border(0.9.dp, Color(0x5500E5FF), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            when {
                galleryUrls.isNotEmpty() -> {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val pageUrl = galleryUrls[page]
                        var pageBmp by remember(pageUrl) { mutableStateOf(bitmapMap[pageUrl]) }
                        LaunchedEffect(pageUrl, bitmapMap[pageUrl]) {
                            val cached = bitmapMap[pageUrl]
                            if (cached != null) {
                                pageBmp = cached
                            } else {
                                val loaded = JarvisHudLiveDataEngine.loadThumbnail(pageUrl)
                                if (loaded != null) {
                                    bitmapMap = bitmapMap + (pageUrl to loaded)
                                    pageBmp = loaded
                                } else {
                                    failedUrls = failedUrls + pageUrl
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(enabled = pageBmp != null) {
                                    saveFeedback = ""
                                    lightboxOpen = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = pageBmp
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = card?.title,
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Transparent, Color(0x9902060F))
                                            )
                                        )
                                )
                            } else {
                                IsometricAiChip3D(52.dp, primary, secondary, accent, pulse)
                            }
                        }
                    }
                }
                card?.isResolvingMedia == true -> {
                    val shift = if (sweep >= 0f) sweep else pulse
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFF041022),
                                        primary.copy(alpha = 0.16f + shift * 0.10f),
                                        secondary.copy(alpha = 0.12f),
                                        Color(0xFF041022)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IsometricAiChip3D(58.dp, primary, secondary, accent, pulse)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "RESOLVING VERIFIED MEDIA...",
                                color = accent,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }
                else -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IsometricAiChip3D(64.dp, primary, secondary, accent, pulse)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (card == null) "ASK VENOM TO SEARCH THE WEB" else "TEXT-ONLY SOURCE",
                            color = Color(0xFF8AA8C7),
                            fontSize = 8.5.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }

            // GLOWING DOT INDICATORS centered neatly on a subtle dark pill scrim at bottom of image frame
            if (dotCount > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xB804070E))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until dotCount) {
                        val isActive = i == safeIndex
                        val dotWidth by animateDpAsState(
                            targetValue = if (isActive) 18.dp else 6.dp,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "carousel_dot_w"
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.5.dp)
                                .width(dotWidth)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isActive) {
                                        Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF9333FF)))
                                    } else {
                                        Brush.horizontalGradient(listOf(Color(0x66C8D8EE), Color(0x66C8D8EE)))
                                    }
                                )
                                .clickable {
                                    uiScope.launch { pagerState.animateScrollToPage(i) }
                                }
                        )
                    }
                }
            }
        }

        // IN-OVERLAY FULL-IMAGE PREVIEW LIGHTBOX (Save to Gallery / Open Source / Close)
        if (lightboxOpen && activeBitmap != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xF0030A18))
                    .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(
                    bitmap = activeBitmap.asImageBitmap(),
                    contentDescription = card?.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 260.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(primary.copy(alpha = 0.22f))
                            .border(0.9.dp, primary.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                            .clickable {
                                uiScope.launch {
                                    val res = JarvisHudLiveDataEngine.saveBitmapToGallery(
                                        context = context,
                                        bitmap = activeBitmap,
                                        title = card?.title.orEmpty()
                                    )
                                    saveFeedback = res.fold(
                                        onSuccess = { it },
                                        onFailure = { "Save failed: ${it.localizedMessage ?: "unknown error"}" }
                                    )
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(painterResource(R.drawable.ic_download), null, tint = accent, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save", color = Color(0xFFF4F9FF), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    if (activeSourceUrl.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(secondary.copy(alpha = 0.24f))
                                .border(0.9.dp, secondary.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                                .clickable { onOpenUrl(activeSourceUrl) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(painterResource(R.drawable.ic_external_link), null, tint = accent, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Source", color = Color(0xFFF4F9FF), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x5522364F))
                            .clickable { lightboxOpen = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(R.drawable.ic_close), "Close preview", tint = Color(0xFFF4F9FF), modifier = Modifier.size(14.dp))
                    }
                }
                if (saveFeedback.isNotBlank()) {
                    Text(
                        text = saveFeedback,
                        color = if (saveFeedback.startsWith("Saved")) Color(0xFF10F5A0) else Color(0xFFFF8FA3),
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (card != null) {
            Text(
                text = card.title,
                color = Color(0xFFF5F9FF),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 20.sp,
                maxLines = if (expanded) 4 else 2,
                overflow = TextOverflow.Ellipsis
            )
            val cleanBody = com.venomai.free.guardian.HomeGuardianPolicy.sanitizeDisplaySummary(card.body)
            if (cleanBody.isNotBlank()) {
                Text(
                    text = cleanBody,
                    color = Color(0xFFC8D8EE),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = if (expanded) 12 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val rawSources = buildList {
                if (activeSourceUrl.isNotBlank()) {
                    add(com.venomai.free.data.model.SearchSourceLink("", activeSourceUrl))
                }
                addAll(card.sources)
            }
            val displaySources = JarvisHudFloatingLayoutHelper.dedupeSourceChips(
                sources = rawSources,
                maxCount = JarvisHudFloatingLayoutHelper.MAX_SOURCE_CHIPS
            )

            if (displaySources.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    displaySources.forEach { src ->
                        val dom = JarvisHudCardClassifier.extractDomain(src.url)
                            .takeUnless { it == "vertexaisearch.cloud.google.com" }
                            ?: src.title.take(22)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(secondary.copy(alpha = 0.22f))
                                .border(0.9.dp, primary.copy(alpha = 0.58f), RoundedCornerShape(999.dp))
                                .clickable { onOpenUrl(src.url) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(painterResource(R.drawable.ic_external_link), null, tint = accent, modifier = Modifier.size(11.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(dom, color = Color(0xFFF4F9FF), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        } else {
            Text(
                text = "Ask any live question by voice (e.g. \"Banana\" or \"Narendra Modi\") or test right inside JARVIS HUD Studio.",
                color = Color(0xFF9EB8D4),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
        }
    }
}

/**
 * COMPACT CLICK-THROUGH FLOATING HUD CARD (DEFAULT OVERLAY MODE).
 * - Zero MATCH_PARENT, zero dark full-screen dim backdrop, zero separate bottom tab bar.
 * - Top capsule is a smooth drag handle; S/M/L chip resizes cleanly.
 * - CORE / WEB / RADAR / SYS / WX chips are merged INSIDE the card.
 * - Every tap outside the card passes straight through to YouTube, Instagram, WhatsApp, or Free Fire.
 */
@Composable
fun JarvisFloatingHudCard(
    config: JarvisHudConfig,
    theme: JarvisHudThemePreset,
    phase: JarvisAssistantPhase,
    cardSize: JarvisHudCardSize,
    isGhostPassThrough: Boolean,
    webIntel: JarvisHudCardData?,
    activeCard: JarvisHudCardData?,
    location: ExactLocationCardState?,
    telemetry: JarvisTelemetrySnapshot,
    weather: JarvisWeatherSnapshot,
    spotlightOverride: JarvisHudCardType? = null,
    onSelectSpotlight: (JarvisHudCardType?) -> Unit = {},
    voiceLevelProvider: () -> Float,
    fadeProgressProvider: () -> Float = { 1f },
    onDragBy: (Float, Float) -> Unit = { _, _ -> },
    onCycleSize: () -> Unit = {},
    onToggleGhost: () -> Unit = {},
    onMinimize: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val primary = Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)
    val accent = Color(theme.accentHex)
    val glassColor = Color(theme.glassHex)
    val reactorAngle = rememberDynamicReactorAngle(phase, voiceLevelProvider)
    val (pulse, sweep) = rememberHudOscillation()
    val wavePhase = sweep * 2f * PI.toFloat() * 3f

    val activeSpotlight: JarvisHudCardType? = when {
        spotlightOverride != null -> spotlightOverride
        activeCard != null -> when (activeCard.type) {
            JarvisHudCardType.WEB_SEARCH,
            JarvisHudCardType.LOCATION,
            JarvisHudCardType.SYSTEM_INFO,
            JarvisHudCardType.WEATHER,
            JarvisHudCardType.AI_RESPONSE,
            JarvisHudCardType.GENERIC_TOOL,
            JarvisHudCardType.MEDIA -> if (config.isCardTypeEnabled(activeCard.type)) activeCard.type else null
            else -> null
        }
        else -> null
    }

    val isThermalElevated = (telemetry.tempC ?: 0f) >= 40.0f
    val allowHeavyFx = !isThermalElevated && config.scanlineAndBracketsEnabled
    val statusDisplayLabel = if (isGhostPassThrough) "LOCKED" else phase.label
    Column(
        modifier = modifier
            .fillMaxWidth()
            .jarvisGlassFrame(
                primary = primary,
                secondary = secondary,
                accent = accent,
                glassColor = glassColor,
                glassOpacity = JarvisHudFloatingLayoutHelper.effectiveFloatingGlassOpacity(config.glassOpacity),
                cutCornerDp = 18.dp,
                drawBrackets = allowHeavyFx,
                scanSweep = -1f, // zero noisy scanlines in Smoked Obsidian VisionOS mode
                ambientBoost = if (!isThermalElevated && config.voiceSyncedGlowEnabled) voiceLevelProvider().coerceIn(0f, 1f) * 0.06f else 0f,
                smokedObsidian = true
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // PREMIUM HEADER BAR (Orb + State | Drag Grip Pill | S/M/L + Ghost + Minimize + Close)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragBy(dragAmount.x, dragAmount.y)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (config.arcReactorFxEnabled) {
                ArcReactorVEmblemCore(
                    size = 22.dp,
                    primary = if (isGhostPassThrough) Color(0xFFFFB300) else primary,
                    secondary = secondary,
                    accent = accent,
                    rotationAngleDeg = reactorAngle * 0.9f,
                    pulse = pulse,
                    showAzimuthDials = false,
                    showParticles = false,
                    voiceLevelProvider = voiceLevelProvider
                )
            } else {
                LightweightReactorDot(size = 18.dp, primary = primary, secondary = secondary, pulse = pulse)
            }
            Spacer(Modifier.width(2.dp))
            Text(
                text = statusDisplayLabel,
                color = if (isGhostPassThrough) Color(0xFFFFB300) else accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            // Subtle rounded drag-grip pill signaling drag & move anywhere
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x66C8D8EE))
            )
            Spacer(Modifier.weight(1f))
            // Width cycle pill (S / M / L) with 32dp touch height
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x880B182E))
                    .border(0.9.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable { onCycleSize() }
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = cardSize.label,
                    color = Color(0xFFF5F9FF),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            // Ghost Pass-Through toggle (32dp touch target — amber/cyan glow when active)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (isGhostPassThrough) Color(0x44FFB300) else Color.Transparent)
                    .border(
                        width = if (isGhostPassThrough) 1.dp else 0.dp,
                        color = if (isGhostPassThrough) Color(0xCCFFB300) else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable { onToggleGhost() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(if (isGhostPassThrough) R.drawable.ic_eye_off else R.drawable.ic_eye),
                    contentDescription = "Ghost Pass-Through",
                    tint = if (isGhostPassThrough) Color(0xFFFFB300) else Color(0xFFC8D8EE),
                    modifier = Modifier.size(16.dp)
                )
            }
            // Minimize (—)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable { onMinimize() },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(11.dp)) {
                    drawLine(
                        color = Color(0xFFC8D8EE),
                        start = Offset(0f, size.height / 2f),
                        end = Offset(size.width, size.height / 2f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            // Close (X)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_close), "Close HUD", tint = Color(0xFFF5F9FF), modifier = Modifier.size(15.dp))
            }
        }

        // MERGED HORIZONTAL CHIP ROW (CORE / WEB / RADAR / SYS / WX) INSIDE CARD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x66040D1C))
                .border(0.7.dp, primary.copy(alpha = 0.26f), RoundedCornerShape(999.dp))
                .padding(horizontal = 3.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tabs = listOf(
                null to "CORE",
                JarvisHudCardType.WEB_SEARCH to "WEB",
                JarvisHudCardType.LOCATION to "RADAR",
                JarvisHudCardType.SYSTEM_INFO to "SYS",
                JarvisHudCardType.WEATHER to "WX"
            )
            tabs.forEach { (typeKey, label) ->
                val active = activeSpotlight == typeKey
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) primary.copy(alpha = 0.24f) else Color.Transparent)
                        .border(
                            width = if (active) 0.8.dp else 0.dp,
                            color = if (active) accent.copy(alpha = 0.78f) else Color.Transparent,
                            shape = RoundedCornerShape(999.dp)
                        )
                        .clickable { onSelectSpotlight(typeKey) }
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) Color(0xFFF4F9FF) else Color(0xFF8AA8C7),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                        maxLines = 1
                    )
                }
            }
        }

        // BOUNDED SCROLLABLE BODY (NO repeated VENOM AI title inside card body)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 390.dp)
                .verticalScroll(rememberScrollState())
        ) {
            when (activeSpotlight) {
                JarvisHudCardType.WEB_SEARCH -> {
                    val webCard = activeCard?.takeIf { it.type == JarvisHudCardType.WEB_SEARCH } ?: webIntel
                    WebIntelSpotlightPanel(
                        card = webCard,
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                        pulse = pulse,
                        sweep = if (allowHeavyFx) sweep else -1f,
                        onOpenUrl = onOpenUrl,
                        embedInsideCard = true
                    )
                }
                JarvisHudCardType.LOCATION -> {
                    LocationRadarSpotlightPanel(
                        location = location,
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                        rotationDeg = reactorAngle * 0.48f,
                        pulse = pulse,
                        sweep = if (allowHeavyFx) sweep else -1f,
                        onOpenUrl = onOpenUrl
                    )
                }
                JarvisHudCardType.SYSTEM_INFO -> {
                    SystemDiagnosticsSpotlightPanel(
                        telemetry = telemetry,
                        activeCard = activeCard?.takeIf { it.type == JarvisHudCardType.SYSTEM_INFO },
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                        sweep = if (allowHeavyFx) sweep else -1f
                    )
                }
                JarvisHudCardType.WEATHER -> {
                    WeatherSpotlightPanel(
                        weather = weather,
                        locationLabel = location?.city?.ifBlank { location.formattedLocation }.orEmpty(),
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                        wavePhase = wavePhase,
                        sweep = if (allowHeavyFx) sweep else -1f
                    )
                }
                null -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val bat = telemetry.batteryPct?.let { "BAT $it%" } ?: "BAT --"
                        val tmp = telemetry.tempC?.let { "${it.toInt()}°C" } ?: ""
                        val ram = telemetry.ramUsedPct?.let { "RAM $it%" } ?: ""
                        val info = listOf(bat, tmp, ram).filter { it.isNotBlank() }.joinToString(" • ")
                        DualChannelVoiceWaveform(
                            primary = primary,
                            secondary = secondary,
                            phase = wavePhase,
                            barCount = 18,
                            height = 20.dp,
                            voiceLevelProvider = voiceLevelProvider,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = info,
                            color = Color(0xFFD5E7FA),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                    }
                }
                else -> {
                    ResponseSpotlightPanel(
                        card = activeCard,
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                        pulse = pulse,
                        sweep = if (allowHeavyFx) sweep else -1f,
                        onOpenUrl = onOpenUrl
                    )
                }
            }
        }
    }
}

@Composable
private fun LocationRadarSpotlightPanel(
    location: ExactLocationCardState?,
    primary: Color,
    secondary: Color,
    accent: Color,
    glassColor: Color,
    glassOpacity: Float,
    rotationDeg: Float,
    pulse: Float,
    sweep: Float,
    onOpenUrl: (String) -> Unit
) {
    val lat = location?.latitude
    val lon = location?.longitude
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 16.dp, drawBrackets = true, scanSweep = sweep)
            .clickable(enabled = location?.mapsUrl?.isNotBlank() == true) { location?.mapsUrl?.let(onOpenUrl) }
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GridCardHeader("LOCATION RADAR", R.drawable.ic_location_pin, primary, accent)
        Box(contentAlignment = Alignment.Center) {
            HolographicEarthGlobe3D(
                size = 188.dp,
                primary = primary,
                secondary = secondary,
                accent = accent,
                rotationDeg = rotationDeg,
                pulse = pulse,
                targetLat = lat,
                targetLon = lon,
                showRadarSweep = true
            )
            Canvas(modifier = Modifier.size(188.dp)) {
                val start = Offset(size.width * 0.50f, size.height * 0.48f)
                val elbow = Offset(size.width * 0.72f, size.height * 0.84f)
                val end = Offset(size.width * 0.96f, size.height * 0.84f)
                drawLine(accent.copy(alpha = 0.78f), start, elbow, 1.2.dp.toPx(), StrokeCap.Round)
                drawLine(primary.copy(alpha = 0.88f), elbow, end, 1.2.dp.toPx(), StrokeCap.Round)
            }
        }
        val locTitle = when {
            location != null && location.village.isNotBlank() && location.city.isNotBlank() && !location.village.equals(location.city, true) ->
                "${location.village}, ${location.city}".uppercase()
            location != null && location.city.isNotBlank() && location.state.isNotBlank() ->
                "${location.city}, ${location.state}".uppercase()
            location != null && location.formattedLocation.isNotBlank() -> location.formattedLocation.uppercase()
            else -> "GPS STANDBY"
        }
        Text(locTitle, color = Color(0xFFF4F9FF), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
        Text(
            text = if (lat != null && lon != null) JarvisHudCardClassifier.formatCoordinates(lat, lon) else "Grant Location & ask Venom where you are",
            color = accent,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace
        )
        location?.formattedLocation?.takeIf { it.isNotBlank() }?.let { fmtLoc ->
            Text(
                text = fmtLoc,
                color = Color(0xFFC7DAED),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (location?.mapsUrl?.isNotBlank() == true) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(primary.copy(alpha = 0.18f))
                    .border(0.9.dp, primary.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(painterResource(R.drawable.ic_external_link), null, tint = accent, modifier = Modifier.size(11.dp))
                Spacer(Modifier.width(5.dp))
                Text("OPEN IN MAPS", color = Color(0xFFF4F9FF), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun SystemDiagnosticsSpotlightPanel(
    telemetry: JarvisTelemetrySnapshot,
    activeCard: JarvisHudCardData?,
    primary: Color,
    secondary: Color,
    accent: Color,
    glassColor: Color,
    glassOpacity: Float,
    sweep: Float
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 16.dp, drawBrackets = true, scanSweep = sweep)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GridCardHeader("SYSTEM & THERMAL DIAGNOSTICS", R.drawable.ic_layers, primary, accent)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            HolographicCircularGauge(
                label = if (telemetry.isCharging) "BAT⚡" else "BAT",
                valueText = telemetry.batteryPct?.let { "$it%" } ?: "--",
                fraction = (telemetry.batteryPct ?: 0) / 100f,
                primary = primary,
                secondary = secondary,
                isAlert = telemetry.isBatteryAlert,
                size = 76.dp
            )
            HolographicCircularGauge(
                label = "TEMP",
                valueText = telemetry.tempC?.let { "${String.format(Locale.US, "%.1f", it)}°C" } ?: "--",
                fraction = telemetry.tempC?.let { ((it - 20f) / 40f).coerceIn(0.05f, 1f) } ?: 0f,
                primary = primary,
                secondary = secondary,
                isAlert = telemetry.isTempAlert,
                size = 76.dp
            )
            HolographicCircularGauge(
                label = "RAM",
                valueText = telemetry.ramUsedPct?.let { "$it%" } ?: "--",
                fraction = (telemetry.ramUsedPct ?: 0) / 100f,
                primary = primary,
                secondary = secondary,
                isAlert = telemetry.isRamAlert,
                size = 76.dp
            )
            HolographicCircularGauge(
                label = "DISK",
                valueText = telemetry.storageUsedPct?.let { "$it%" } ?: "--",
                fraction = (telemetry.storageUsedPct ?: 0) / 100f,
                primary = primary,
                secondary = secondary,
                isAlert = telemetry.isStorageAlert,
                size = 76.dp
            )
        }
        DiagnosticBarMetric(
            label = "MEMORY (RAM)",
            valueText = if (telemetry.ramUsedGb != null && telemetry.ramTotalGb != null) {
                "${String.format(Locale.US, "%.1f / %.1f GB", telemetry.ramUsedGb, telemetry.ramTotalGb)} (${telemetry.ramUsedPct ?: 0}%)"
            } else "--",
            fraction = (telemetry.ramUsedPct ?: 0) / 100f,
            primary = if (telemetry.isRamAlert) Color(0xFFFFB300) else primary,
            secondary = secondary
        )
        DiagnosticBarMetric(
            label = "INTERNAL STORAGE",
            valueText = if (telemetry.storageUsedGb != null && telemetry.storageTotalGb != null) {
                "${JarvisHudCardClassifier.formatGb(telemetry.storageFreeGb ?: 0f)} FREE / ${JarvisHudCardClassifier.formatGb(telemetry.storageTotalGb)}"
            } else "--",
            fraction = (telemetry.storageUsedPct ?: 0) / 100f,
            primary = if (telemetry.isStorageAlert) Color(0xFFFFB300) else accent,
            secondary = secondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x55061528))
                .border(0.8.dp, primary.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(0.9f)) {
                Text("NETWORK • ${telemetry.networkLabel.uppercase(Locale.ENGLISH)}", color = Color(0xFFF4F9FF), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("PING ${telemetry.pingMs?.let { "${it} ms" } ?: "--"}", color = accent, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
            PingSparklineCanvas(telemetry.pingHistory, primary, secondary, Modifier.weight(1f).height(24.dp))
        }
        val devLine = listOf(telemetry.deviceModel, telemetry.androidVersion).filter { it.isNotBlank() }.joinToString("  •  ")
        if (devLine.isNotBlank()) {
            Text(devLine, color = Color(0xFF93ADC9), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (activeCard != null && activeCard.body.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x5507172C))
                    .border(0.8.dp, secondary.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = activeCard.body,
                    color = Color(0xFFDCECFB),
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun WeatherSpotlightPanel(
    weather: JarvisWeatherSnapshot,
    locationLabel: String,
    primary: Color,
    secondary: Color,
    accent: Color,
    glassColor: Color,
    glassOpacity: Float,
    wavePhase: Float,
    sweep: Float
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 16.dp, drawBrackets = true, scanSweep = sweep)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GridCardHeader("ATMOSPHERIC TELEMETRY", R.drawable.ic_bolt, primary, accent)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HolographicWeatherRainGlyph(weather.kind, 84.dp, primary, secondary, wavePhase, isNight = weather.isNight)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = weather.tempC?.let { "$it°C" } ?: "--°",
                    color = Color(0xFFF4F9FF),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = if (weather.hasLiveData) weather.conditionLabel else weather.statusText.uppercase(),
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                if (locationLabel.isNotBlank()) {
                    Text(locationLabel.uppercase(), color = Color(0xFF9EB8D4), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Text("HUMIDITY ${weather.humidityPct?.let { "$it%" } ?: "--"}", color = Color(0xFFCDE0F3), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text("WIND ${weather.windKph?.let { "$it km/h" } ?: "--"}", color = Color(0xFFCDE0F3), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
        if (weather.hourly.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x55061528))
                    .border(0.8.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                weather.hourly.take(4).forEach { slot ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(slot.hourLabel, color = Color(0xFF93ADC9), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        HolographicWeatherRainGlyph(slot.kind, 24.dp, primary, secondary, wavePhase, isNight = slot.isNight)
                        Text("${slot.tempC}°C", color = Color(0xFFF4F9FF), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResponseSpotlightPanel(
    card: JarvisHudCardData?,
    primary: Color,
    secondary: Color,
    accent: Color,
    glassColor: Color,
    glassOpacity: Float,
    pulse: Float,
    sweep: Float,
    onOpenUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 16.dp, drawBrackets = true, scanSweep = sweep)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GridCardHeader(card?.tag ?: "HOLO // RESPONSE", R.drawable.ic_spark, primary, accent)
        val displayTitle = card?.title?.trim().orEmpty()
        if (displayTitle.isNotBlank() && !displayTitle.equals("VENOM AI", ignoreCase = true)) {
            Text(
                text = displayTitle,
                color = Color(0xFFF4F9FF),
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        val cleanResponse = com.venomai.free.guardian.HomeGuardianPolicy.sanitizeDisplaySummary(
            card?.body?.ifBlank { card.subtitle }.orEmpty(),
            fallback = "Standing by for live voice command."
        )
        Text(
            text = cleanResponse,
            color = Color(0xFFD5E7FA),
            fontSize = 13.5.sp,
            lineHeight = 19.sp
        )
        if (card != null && card.sources.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                card.sources.take(4).forEach { src ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(secondary.copy(alpha = 0.2f))
                            .border(0.8.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                            .clickable { onOpenUrl(src.url) }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(painterResource(R.drawable.ic_external_link), null, tint = accent, modifier = Modifier.size(10.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(JarvisHudCardClassifier.extractDomain(src.url), color = Color(0xFFF0F7FF), fontSize = 9.5.sp, maxLines = 1)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(accent.copy(alpha = 0.55f + pulse * 0.45f)))
            Spacer(Modifier.width(5.dp))
            Text("LIVE INTELLIGENCE", color = accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun LightweightReactorDot(
    size: Dp,
    primary: Color,
    secondary: Color,
    pulse: Float
) {
    Canvas(modifier = Modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension * 0.42f
        drawCircle(Brush.radialGradient(listOf(primary.copy(alpha = 0.28f + pulse * 0.14f), Color.Transparent), c, r * 1.2f), r * 1.2f, c)
        drawCircle(Brush.linearGradient(listOf(primary, secondary)), r, c, style = Stroke(2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.85f), r * 0.25f, c)
    }
}

@Composable
private fun DiagnosticBarMetric(
    label: String,
    valueText: String,
    fraction: Float,
    primary: Color,
    secondary: Color
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFF8FB0CE), fontSize = 8.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text(valueText, color = Color(0xFFF4F9FF), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, maxLines = 1)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x33FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(4.dp)
                    .background(Brush.horizontalGradient(listOf(primary, secondary)))
            )
        }
    }
}

@Composable
private fun PingSparklineCanvas(
    history: List<Int>,
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (history.size >= 2) {
            val maxP = (history.maxOrNull() ?: 100).coerceAtLeast(30).toFloat()
            val path = Path()
            history.forEachIndexed { idx, v ->
                val x = size.width * (idx.toFloat() / (history.size - 1))
                val y = size.height * (1f - (v / maxP).coerceIn(0.05f, 0.95f))
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Brush.horizontalGradient(listOf(primary, secondary)), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
        } else {
            drawLine(primary.copy(alpha = 0.28f), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx())
        }
    }
}

/**
 * SCREEN 2 — 2x3 HOLOGRAPHIC COMPONENT GRID SYSTEM (100% live real data).
 */
@Composable
fun JarvisComponentGridContent(
    theme: JarvisHudThemePreset,
    glassOpacity: Float,
    webIntel: JarvisHudCardData?,
    weather: JarvisWeatherSnapshot,
    location: ExactLocationCardState?,
    telemetry: JarvisTelemetrySnapshot,
    comm: JarvisCommSnapshot,
    missionSteps: List<JarvisMissionStep>,
    voiceLevelProvider: () -> Float,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)
    val accent = Color(theme.accentHex)
    val glassColor = Color(theme.glassHex)
    val (pulse, sweep) = rememberHudOscillation()
    val angle = sweep * 360f
    val wavePhase = sweep * 2f * PI.toFloat() * 3f
    var gridThumb by remember(webIntel?.imageUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(webIntel?.imageUrl) {
        val url = webIntel?.imageUrl.orEmpty()
        gridThumb = if (url.isNotBlank()) JarvisHudLiveDataEngine.loadThumbnail(url) else null
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Row 1: WEB INTELLIGENCE + WEATHER LIVE
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val wi = webIntel
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(228.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp, scanSweep = sweep)
                    .clickable(enabled = wi?.primaryUrl?.isNotBlank() == true) { wi?.primaryUrl?.let(onOpenUrl) }
                    .padding(10.dp)
            ) {
                GridCardHeader("WEB INTELLIGENCE", R.drawable.ic_spark, primary, accent)
                Spacer(modifier = Modifier.height(6.dp))
                val bmp = gridThumb
                if (bmp != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(0.8.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    ) {
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = wi?.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = wi?.title?.uppercase() ?: "",
                        color = Color(0xFFF4F9FF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IsometricAiChip3D(44.dp, primary, secondary, accent, pulse)
                        Text(
                            text = if (wi?.isResolvingMedia == true) "RESOLVING..." else (wi?.title?.uppercase() ?: "AWAITING SEARCH"),
                            color = Color(0xFFF4F9FF),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 12.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = wi?.body?.ifBlank { wi.subtitle }
                        ?: "Use the Web Image tester above or ask Venom by voice.",
                    color = Color(0xFFB5CCE4),
                    fontSize = 9.5.sp,
                    lineHeight = 12.5.sp,
                    maxLines = if (bmp != null) 3 else 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (wi != null) Color(0xFFFFB300) else Color(0xFF475569)))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (wi != null) "LIVE INTELLIGENCE" else "STANDBY",
                        color = if (wi != null) Color(0xFFFFB300) else Color(0xFF7B93AC),
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(228.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp)
                    .padding(10.dp)
            ) {
                GridCardHeader("WEATHER LIVE", R.drawable.ic_bolt, primary, accent)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HolographicWeatherRainGlyph(weather.kind, 52.dp, primary, secondary, wavePhase, isNight = weather.isNight)
                    Column {
                        Text(
                            text = weather.tempC?.let { "$it°C" } ?: "--°",
                            color = Color(0xFFF4F9FF),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = if (weather.hasLiveData) weather.conditionLabel else weather.statusText.uppercase(),
                            color = accent,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (weather.hourly.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x44061528))
                            .border(0.7.dp, primary.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                            .padding(vertical = 5.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        weather.hourly.take(4).forEach { slot ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(slot.hourLabel, color = Color(0xFF93ADC9), fontSize = 7.5.sp, fontFamily = FontFamily.Monospace)
                                HolographicWeatherRainGlyph(slot.kind, 16.dp, primary, secondary, wavePhase, isNight = slot.isNight)
                                Text("${slot.tempC}°", color = Color(0xFFF4F9FF), fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }

        // Row 2: LOCATION RADAR + SYSTEM TELEMETRY
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val radarLoc = location
            val radarLat = radarLoc?.latitude
            val radarLon = radarLoc?.longitude
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(222.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp)
                    .clickable(enabled = radarLoc?.mapsUrl?.isNotBlank() == true) { radarLoc?.mapsUrl?.let(onOpenUrl) }
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GridCardHeader("LOCATION RADAR", R.drawable.ic_location_pin, primary, accent)
                Spacer(modifier = Modifier.height(4.dp))
                HolographicEarthGlobe3D(126.dp, primary, secondary, accent, angle * 0.5f, pulse, radarLat, radarLon, showRadarSweep = true)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = radarLoc?.city?.takeIf { it.isNotBlank() }?.uppercase()
                        ?: radarLoc?.formattedLocation?.takeIf { it.isNotBlank() }?.uppercase()
                        ?: "AWAITING GPS",
                    color = Color(0xFFF4F9FF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (radarLat != null && radarLon != null) {
                        JarvisHudCardClassifier.formatCoordinates(radarLat, radarLon)
                    } else "Location permission required",
                    color = accent.copy(alpha = 0.85f),
                    fontSize = 7.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(222.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp)
                    .padding(10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                GridCardHeader("SYSTEM TELEMETRY", R.drawable.ic_layers, primary, accent)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    HolographicCircularGauge(
                        label = "BAT",
                        valueText = telemetry.batteryPct?.let { "$it%" } ?: "--",
                        fraction = (telemetry.batteryPct ?: 0) / 100f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = telemetry.isBatteryAlert,
                        size = 62.dp
                    )
                    HolographicCircularGauge(
                        label = "TMP",
                        valueText = telemetry.tempC?.let { "${it.toInt()}°C" } ?: "--",
                        fraction = telemetry.tempC?.let { ((it - 20f) / 40f).coerceIn(0.05f, 1f) } ?: 0f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = telemetry.isTempAlert,
                        size = 62.dp
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    HolographicCircularGauge(
                        label = "RAM",
                        valueText = telemetry.ramUsedPct?.let { "$it%" } ?: "--",
                        fraction = (telemetry.ramUsedPct ?: 0) / 100f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = telemetry.isRamAlert,
                        size = 62.dp
                    )
                    HolographicCircularGauge(
                        label = "DISK",
                        valueText = telemetry.storageUsedPct?.let { "$it%" } ?: "--",
                        fraction = (telemetry.storageUsedPct ?: 0) / 100f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = telemetry.isStorageAlert,
                        size = 62.dp
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${telemetry.networkLabel} ${telemetry.pingMs?.let { "${it}ms" } ?: ""}".trim(),
                        color = accent,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(6.dp))
                    PingSparklineCanvas(telemetry.pingHistory, primary, secondary, Modifier.weight(1f).height(14.dp))
                }
            }
        }

        // Row 3: COMMUNICATION HUD + MISSION STATUS
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(198.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp)
                    .padding(10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                GridCardHeader("COMMUNICATION HUD", R.drawable.ic_chat, primary, accent)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x55122640)).border(1.dp, primary.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(R.drawable.ic_shield), null, tint = accent, modifier = Modifier.size(16.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (comm.isAvailable) comm.senderName else "Standby",
                            color = Color(0xFFF4F9FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(if (comm.isAvailable) Color(0xFF10F5A0) else Color(0xFF64748B)))
                            Spacer(Modifier.width(4.dp))
                            Text(if (comm.isAvailable) comm.appLabel else comm.statusText, color = Color(0xFF9EB8D4), fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x44061528)).border(0.75.dp, primary.copy(alpha = 0.30f), RoundedCornerShape(8.dp)).padding(8.dp)
                ) {
                    Text(
                        text = if (comm.isAvailable) comm.messagePreview else "Incoming redacted-safe messages will appear here.",
                        color = Color(0xFFD5E6F7),
                        fontSize = 10.sp,
                        lineHeight = 13.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HolographicOscilloscopeWave(primary, secondary, wavePhase, voiceLevelProvider)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(198.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                GridCardHeader("MISSION STATUS", R.drawable.ic_bolt, primary, accent)
                if (missionSteps.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No active command steps.\nTrigger any voice command to track execution.",
                            color = Color(0xFF8AA4C0),
                            fontSize = 9.5.sp,
                            lineHeight = 13.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    missionSteps.takeLast(3).forEach { step ->
                        val stepCol = when (step.state) {
                            JarvisMissionState.DONE -> Color(0xFF00E5FF)
                            JarvisMissionState.ACTIVE -> secondary
                            JarvisMissionState.ERROR -> Color(0xFFFF4D6D)
                            JarvisMissionState.NEXT -> Color(0xFF64748B)
                        }
                        val stateTag = when (step.state) {
                            JarvisMissionState.DONE -> "DONE:"
                            JarvisMissionState.ACTIVE -> "ACTIVE:"
                            JarvisMissionState.ERROR -> "ERROR:"
                            JarvisMissionState.NEXT -> "NEXT:"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Color(0x44061528)).border(0.75.dp, stepCol.copy(alpha = 0.45f), RoundedCornerShape(9.dp)).padding(horizontal = 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(modifier = Modifier.size(22.dp).clip(CircleShape).border(1.4.dp, stepCol, CircleShape), contentAlignment = Alignment.Center) {
                                if (step.state == JarvisMissionState.DONE) {
                                    Icon(painterResource(R.drawable.ic_check), null, tint = stepCol, modifier = Modifier.size(12.dp))
                                } else {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(stepCol.copy(alpha = 0.85f)))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("$stateTag ${step.label}", color = Color(0xFFF4F9FF), fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(3.dp))
                                Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)).background(Color(0x33FFFFFF))) {
                                    Box(Modifier.fillMaxWidth(step.progress.coerceIn(0f, 1f)).height(3.dp).background(Brush.horizontalGradient(listOf(primary, stepCol))))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GridCardHeader(
    title: String,
    iconRes: Int,
    primary: Color,
    accent: Color
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(iconRes), null, tint = accent, modifier = Modifier.size(12.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = title,
            color = Color(0xFFE9F4FF),
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(Modifier.width(16.dp).height(2.dp).background(primary.copy(alpha = 0.55f)))
    }
}

/**
 * Compact floating holographic result card / minimized capsule over any Android app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisHudCardSurface(
    card: JarvisHudCardData,
    config: JarvisHudConfig,
    theme: JarvisHudThemePreset,
    weatherSnapshot: JarvisWeatherSnapshot = JarvisWeatherSnapshot(),
    voiceLevelProvider: () -> Float,
    fadeProgressProvider: () -> Float = { 1f },
    onOpenUrl: (String) -> Unit = {},
    onRestoreFromCapsule: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val primary = if (card.isError) Color(0xFFFF4D6D) else Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)
    val accent = if (card.isError) Color(0xFFFFA5B4) else Color(theme.accentHex)
    val glassColor = Color(theme.glassHex)
    val (pulse, sweep) = rememberHudOscillation()
    val angle = sweep * 360f
    val isCapsule = config.displayMode == JarvisHudDisplayMode.DYNAMIC_CAPSULE ||
        config.displayMode == JarvisHudDisplayMode.FULL_SCREEN_JARVIS

    val resolvedWeatherKind = if (weatherSnapshot.hasLiveData) {
        weatherSnapshot.kind
    } else {
        JarvisHudCardClassifier.inferWeatherKindFromText(card.subtitle + " " + card.body)
    }
    var cardThumb by remember(card.imageUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(card.imageUrl) {
        val url = card.imageUrl
        cardThumb = if (url.isNotBlank()) JarvisHudLiveDataEngine.loadThumbnail(url) else null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .jarvisGlassFrame(
                primary = primary,
                secondary = secondary,
                accent = accent,
                glassColor = glassColor,
                glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                cutCornerDp = if (isCapsule) 14.dp else 16.dp,
                drawBrackets = config.scanlineAndBracketsEnabled,
                scanSweep = if (config.scanlineAndBracketsEnabled) sweep else -1f,
                ambientBoost = if (config.voiceSyncedGlowEnabled) voiceLevelProvider().coerceIn(0f, 1f) * 0.10f else 0f
            )
            .drawWithContent {
                drawContent()
                val progress = fadeProgressProvider().coerceIn(0f, 1f)
                if (!card.isPinned && config.autoFadeSeconds > 0) {
                    val pad = 16.dp.toPx()
                    val span = (size.width - pad * 2f).coerceAtLeast(0f)
                    drawLine(
                        Brush.horizontalGradient(listOf(primary, secondary)),
                        Offset(pad, size.height - 2.dp.toPx()),
                        Offset(pad + span * progress, size.height - 2.dp.toPx()),
                        2.dp.toPx(),
                        StrokeCap.Round
                    )
                }
            }
            .clickable {
                if (isCapsule && config.displayMode == JarvisHudDisplayMode.FULL_SCREEN_JARVIS) {
                    onRestoreFromCapsule()
                } else if (card.primaryUrl.isNotBlank()) {
                    onOpenUrl(card.primaryUrl)
                }
            }
            .padding(horizontal = 14.dp, vertical = if (isCapsule) 9.dp else 12.dp)
    ) {
        if (isCapsule) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArcReactorVEmblemCore(34.dp, primary, secondary, accent, angle, pulse, showAzimuthDials = false, showParticles = false, voiceLevelProvider = voiceLevelProvider)
                Column(modifier = Modifier.weight(1f)) {
                    Text(card.title, color = Color(0xFFF4F9FF), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = card.metrics.joinToString(" • ") { "${it.label} ${it.value}" }.ifBlank { card.body.ifBlank { card.subtitle } },
                        color = Color(0xFF9EB8D4),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(painterResource(R.drawable.ic_close), "Dismiss", tint = Color(0xFFC5D8EC), modifier = Modifier.size(16.dp).clickable { onDismiss() })
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (card.isLiveIndicator) Color(0xFFFFB300) else primary))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = card.tag,
                        color = accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(modifier = Modifier.size(20.dp).clip(CircleShape).clickable { onTogglePin() }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(6.dp).clip(CircleShape).border(1.dp, if (card.isPinned) primary else Color(0x66B6CADF), CircleShape).background(if (card.isPinned) primary else Color.Transparent))
                    }
                    Spacer(Modifier.width(4.dp))
                    Icon(painterResource(R.drawable.ic_close), "Dismiss", tint = Color(0xFFC5D8EC), modifier = Modifier.size(15.dp).clickable { onDismiss() })
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val thumb = cardThumb
                    when {
                        card.type == JarvisHudCardType.LOCATION ->
                            HolographicEarthGlobe3D(64.dp, primary, secondary, accent, angle * 0.6f, pulse, card.latitude, card.longitude, showRadarSweep = true)
                        card.type == JarvisHudCardType.WEB_SEARCH && thumb != null ->
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = card.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            )
                        card.type == JarvisHudCardType.WEB_SEARCH ->
                            IsometricAiChip3D(52.dp, primary, secondary, accent, pulse)
                        card.type == JarvisHudCardType.WEATHER ->
                            HolographicWeatherRainGlyph(resolvedWeatherKind, 48.dp, primary, secondary, sweep * 2f * PI.toFloat() * 3f, isNight = weatherSnapshot.isNight)
                        config.arcReactorFxEnabled ->
                            ArcReactorVEmblemCore(48.dp, primary, secondary, accent, angle, pulse, showAzimuthDials = false, showParticles = false, voiceLevelProvider = voiceLevelProvider)
                        else ->
                            LightweightReactorDot(42.dp, primary, secondary, pulse)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(card.title, color = Color(0xFFF4F9FF), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (card.subtitle.isNotBlank()) {
                            Text(card.subtitle, color = accent, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (card.body.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(card.body, color = Color(0xFFC7DAED), fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (card.metrics.isNotEmpty()) {
                    val gauges = card.metrics.filter { it.fraction >= 0f }
                    if (gauges.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            gauges.take(4).forEach { m ->
                                HolographicCircularGauge(m.label, m.value, m.fraction, primary, secondary, m.isAlert, size = 56.dp)
                            }
                        }
                    }
                }
                if (card.sources.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        card.sources.take(4).forEach { src ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(secondary.copy(alpha = 0.16f))
                                    .border(0.75.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .clickable { onOpenUrl(src.url) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(painterResource(R.drawable.ic_external_link), null, tint = accent, modifier = Modifier.size(10.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(JarvisHudCardClassifier.extractDomain(src.url), color = Color(0xFFE5F2FF), fontSize = 9.5.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
