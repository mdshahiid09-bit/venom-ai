package com.venomai.free.jarvishud

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.ExactLocationCardState
import kotlinx.coroutines.delay
import kotlin.math.PI

/**
 * Dynamic RPM rotation driver matching the requested reference spec:
 * - IDLE: ~12 RPM
 * - PROCESSING / THINKING: ~52 RPM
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
                JarvisAssistantPhase.PROCESSING, JarvisAssistantPhase.THINKING -> 52f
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
    val inf = rememberInfiniteTransition(label = "jarvis_osc")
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

/**
 * SCREEN 1 — FULL-SCREEN FLOATING JARVIS INTERFACE (1:1 faithful to Reference Image 1).
 * Zero dummy data, zero unnecessary action buttons; every metric, card, and waveform is real.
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
    voiceLevelProvider: () -> Float,
    onOpenUrl: (String) -> Unit,
    onMicPortalClick: () -> Unit,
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
    var webExpanded by remember { mutableStateOf(false) }

    val displayCard = activeCard?.takeIf {
        it.type == JarvisHudCardType.WEB_SEARCH || it.type == JarvisHudCardType.AI_RESPONSE ||
            it.type == JarvisHudCardType.GENERIC_TOOL || it.type == JarvisHudCardType.MEDIA
    } ?: webIntel

    var cachedThumb by remember(displayCard?.imageUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(displayCard?.imageUrl) {
        val url = displayCard?.imageUrl.orEmpty()
        cachedThumb = if (url.isNotBlank()) JarvisHudLiveDataEngine.loadThumbnail(url) else null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF030610).copy(alpha = (config.glassOpacity * 0.90f).coerceIn(0.60f, 0.93f)),
                        Color(0xFF071426).copy(alpha = (config.glassOpacity * 0.86f).coerceIn(0.55f, 0.90f)),
                        Color(0xFF030610).copy(alpha = (config.glassOpacity * 0.94f).coerceIn(0.65f, 0.95f))
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // A. TOP STATUS CAPSULE (Mini V-Reactor + VENOM AI + Live Audio Waveform + Min/Close)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .jarvisGlassFrame(
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = config.glassOpacity,
                        cutCornerDp = 22.dp,
                        drawBrackets = false,
                        scanSweep = -1f
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ArcReactorVEmblemCore(
                    size = 40.dp,
                    primary = primary,
                    secondary = secondary,
                    accent = accent,
                    rotationAngleDeg = reactorAngle * 0.9f,
                    pulse = pulse,
                    showAzimuthDials = false,
                    showParticles = false,
                    voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.2f })
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.width(96.dp)) {
                    Text(
                        text = "VENOM AI",
                        color = Color(0xFFF4F9FF),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = phase.label,
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                DualChannelVoiceWaveform(
                    primary = primary,
                    secondary = secondary,
                    phase = wavePhase,
                    barCount = 18,
                    height = 28.dp,
                    voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.22f }),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                // Minimal bound HUD actions: Minimize & Close
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onMinimize() },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(12.dp)) {
                        drawLine(Color(0xFFC7DAEE), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 2.dp.toPx(), StrokeCap.Round)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close HUD",
                        tint = Color(0xFFC7DAEE),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // B. CENTRAL 3D V-SHAPED ARC REACTOR CORE
            ArcReactorVEmblemCore(
                size = 210.dp,
                primary = primary,
                secondary = secondary,
                accent = accent,
                rotationAngleDeg = reactorAngle,
                pulse = pulse,
                showAzimuthDials = config.scanlineAndBracketsEnabled,
                showParticles = config.particlesEnabled,
                voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.22f })
            )

            // C. LIVE WEB INTELLIGENCE / ACTIVE RESPONSE CARD (natural tap expansion, zero fake buttons)
            if (displayCard != null && config.isCardTypeEnabled(displayCard.type)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jarvisGlassFrame(
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            glassColor = glassColor,
                            glassOpacity = config.glassOpacity,
                            cutCornerDp = 16.dp,
                            drawBrackets = config.scanlineAndBracketsEnabled,
                            scanSweep = if (config.scanlineAndBracketsEnabled) sweep else -1f
                        )
                        .clickable {
                            if (displayCard.primaryUrl.isNotBlank() && webExpanded) {
                                onOpenUrl(displayCard.primaryUrl)
                            } else {
                                webExpanded = !webExpanded
                            }
                        }
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val thumb = cachedThumb
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = displayCard.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x5508172B))
                                    .border(0.8.dp, primary.copy(alpha = 0.36f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                IsometricAiChip3D(54.dp, primary, secondary, accent, pulse)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayCard.title,
                                color = Color(0xFFF4F9FF),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = if (webExpanded) 2 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            if (displayCard.body.isNotBlank()) {
                                Text(
                                    text = displayCard.body,
                                    color = Color(0xFFC5D7EB),
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    maxLines = if (webExpanded) 5 else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = displayCard.subtitle.ifBlank { displayCard.tag },
                            color = Color(0xFF93ADC9),
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (displayCard.isLiveIndicator) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFFB300))
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "LIVE INTELLIGENCE",
                                color = Color(0xFFFFB300),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // D & E. 3D HOLOGRAM LOCATION RADAR + CURVED SIDE TELEMETRY ARCS
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
            ) {
                // Left curved arc telemetry (real BatteryManager + Thermal sensor)
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column {
                        Text("BATTERY:", color = Color(0xFF8FB0CE), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(
                            text = telemetry.batteryPct?.let { "$it%" } ?: "--",
                            color = if (telemetry.isCharging) Color(0xFF10F5A0) else Color(0xFFF4F9FF),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Column {
                        Text("TEMP:", color = Color(0xFF8FB0CE), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(
                            text = telemetry.tempC?.let { "${it.toInt()}°C" } ?: "--",
                            color = if ((telemetry.tempC ?: 0f) >= 40f) Color(0xFFFFB300) else Color(0xFFF4F9FF),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // Center rotating 3D Earth Globe with real GPS beacon
                HolographicEarthGlobe3D(
                    size = 166.dp,
                    primary = primary,
                    secondary = secondary,
                    accent = accent,
                    rotationDeg = reactorAngle * 0.45f,
                    pulse = pulse,
                    targetLat = location?.latitude,
                    targetLon = location?.longitude,
                    showRadarSweep = true,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clickable {
                            location?.mapsUrl?.takeIf { it.isNotBlank() }?.let(onOpenUrl)
                        }
                )

                // Top-right leader-line real location readout
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 2.dp),
                    horizontalAlignment = Alignment.End
                ) {
                val loc = location
                val locTitle = when {
                    loc != null && loc.village.isNotBlank() && loc.city.isNotBlank() && !loc.village.equals(loc.city, true) ->
                        "${loc.village}, ${loc.city}".uppercase()
                    loc != null && loc.city.isNotBlank() -> loc.city.uppercase()
                    loc != null && loc.formattedLocation.isNotBlank() -> loc.formattedLocation.uppercase()
                    else -> "GPS STANDBY"
                }
                    Text(
                        text = locTitle,
                        color = Color(0xFFF4F9FF),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val locLat = loc?.latitude
                    val locLon = loc?.longitude
                    Text(
                        text = if (locLat != null && locLon != null) {
                            JarvisHudCardClassifier.formatCoordinates(locLat, locLon)
                        } else {
                            "Awaiting GPS fix"
                        },
                        color = accent.copy(alpha = 0.85f),
                        fontSize = 8.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                // Right curved arc telemetry (real RAM + Ping)
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 2.dp, top = 26.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("RAM:", color = Color(0xFF8FB0CE), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(
                            text = telemetry.ramUsedPct?.let { "$it%" } ?: "--",
                            color = Color(0xFFF4F9FF),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("PING:", color = Color(0xFF8FB0CE), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(
                            text = telemetry.pingMs?.let { "${it}ms" } ?: "--",
                            color = accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // F. BOTTOM WEATHER HOLOGRAM CAPSULE (real Open-Meteo current + 4h forecast)
            if (config.showWeatherCards) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jarvisGlassFrame(
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            glassColor = glassColor,
                            glassOpacity = config.glassOpacity,
                            cutCornerDp = 14.dp,
                            drawBrackets = false
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HolographicWeatherRainGlyph(
                        kind = weather.kind,
                        size = 38.dp,
                        primary = primary,
                        secondary = secondary,
                        phase = wavePhase
                    )
                    Column {
                        Text(
                            text = weather.tempC?.let { "$it°C" } ?: "--°",
                            color = Color(0xFFF4F9FF),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = if (weather.hasLiveData) weather.conditionLabel else weather.statusText.uppercase(),
                            color = Color(0xFF9EB8D4),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    weather.hourly.take(4).forEach { slot ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(slot.hourLabel, color = Color(0xFF8EA7C2), fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                            Spacer(modifier = Modifier.height(2.dp))
                            HolographicWeatherRainGlyph(slot.kind, 18.dp, primary, secondary, wavePhase)
                            Text("${slot.tempC}°", color = Color(0xFFF4F9FF), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }

            // G. BOTTOM VOICE PORTAL (Glowing circular mic core + wide dual-channel waveform)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    DualChannelVoiceWaveform(
                        primary = primary,
                        secondary = secondary,
                        phase = wavePhase,
                        barCount = 14,
                        height = 38.dp,
                        voiceLevelProvider = voiceLevelProvider,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clickable { onMicPortalClick() },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val r = size.minDimension * 0.44f
                            val amp = voiceLevelProvider().coerceIn(0.08f, 1f)
                            drawCircle(
                                Brush.radialGradient(listOf(primary.copy(alpha = 0.42f + amp * 0.2f), secondary.copy(alpha = 0.22f), Color.Transparent)),
                                r * 1.18f,
                                c
                            )
                            drawCircle(
                                Brush.sweepGradient(listOf(primary, secondary, accent, primary)),
                                r,
                                c,
                                style = Stroke(3.dp.toPx())
                            )
                            drawCircle(Color(0xFF071324), r * 0.78f, c)
                            drawCircle(primary.copy(alpha = 0.75f), r * 0.78f, c, style = Stroke(1.4.dp.toPx()))
                        }
                        Icon(
                            painter = painterResource(id = R.drawable.ic_mic),
                            contentDescription = "Voice Portal",
                            tint = accent,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    DualChannelVoiceWaveform(
                        primary = secondary,
                        secondary = primary,
                        phase = wavePhase + 1.2f,
                        barCount = 14,
                        height = 38.dp,
                        voiceLevelProvider = voiceLevelProvider,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = phase.label,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.6.sp
                )
            }
        }
    }
}

/**
 * SCREEN 2 — 2x3 HOLOGRAPHIC COMPONENT GRID SYSTEM (1:1 faithful to Reference Image 2).
 * All 6 modules are bound strictly to live system services, GPS, Open-Meteo, notifications, & tool state.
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

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Row 1: WEB INTELLIGENCE + WEATHER LIVE
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card 1: Web Intelligence
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(216.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp, scanSweep = sweep)
                    .clickable(enabled = webIntel?.primaryUrl?.isNotBlank() == true) {
                        webIntel?.primaryUrl?.let(onOpenUrl)
                    }
                    .padding(10.dp)
            ) {
                GridCardHeader("WEB INTELLIGENCE", R.drawable.ic_spark, primary, accent)
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IsometricAiChip3D(44.dp, primary, secondary, accent, pulse)
                    Text(
                        text = webIntel?.title?.uppercase() ?: "AWAITING SEARCH",
                        color = Color(0xFFF4F9FF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 12.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                val wi = webIntel
                Text(
                    text = wi?.body?.ifBlank { wi.subtitle }
                        ?: "Ask Venom to search the web to stream live grounded headlines here.",
                    color = Color(0xFFB5CCE4),
                    fontSize = 9.5.sp,
                    lineHeight = 12.5.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (webIntel != null) Color(0xFFFFB300) else Color(0xFF475569)))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (webIntel != null) "LIVE INTELLIGENCE" else "STANDBY",
                        color = if (webIntel != null) Color(0xFFFFB300) else Color(0xFF7B93AC),
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }

            // Card 2: Weather Live
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(216.dp)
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
                    HolographicWeatherRainGlyph(weather.kind, 52.dp, primary, secondary, wavePhase)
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
                                HolographicWeatherRainGlyph(slot.kind, 16.dp, primary, secondary, wavePhase)
                                Text("${slot.tempC}°", color = Color(0xFFF4F9FF), fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }

        // Row 2: LOCATION RADAR + SYSTEM TELEMETRY (2x2 Gauges + Ping Sparkline)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card 3: Location Radar
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(216.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp)
                    .clickable(enabled = location?.mapsUrl?.isNotBlank() == true) {
                        location?.mapsUrl?.let(onOpenUrl)
                    }
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GridCardHeader("LOCATION RADAR", R.drawable.ic_location_pin, primary, accent)
                Spacer(modifier = Modifier.height(4.dp))
                HolographicEarthGlobe3D(
                    size = 124.dp,
                    primary = primary,
                    secondary = secondary,
                    accent = accent,
                    rotationDeg = angle * 0.5f,
                    pulse = pulse,
                    targetLat = location?.latitude,
                    targetLon = location?.longitude,
                    showRadarSweep = true
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = location?.city?.takeIf { it.isNotBlank() }?.uppercase()
                        ?: location?.formattedLocation?.takeIf { it.isNotBlank() }?.uppercase()
                        ?: "AWAITING GPS",
                    color = Color(0xFFF4F9FF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val radarLoc = location
                val radarLat = radarLoc?.latitude
                val radarLon = radarLoc?.longitude
                Text(
                    text = if (radarLat != null && radarLon != null) {
                        JarvisHudCardClassifier.formatCoordinates(radarLat, radarLon)
                    } else {
                        "Location permission required"
                    },
                    color = accent.copy(alpha = 0.85f),
                    fontSize = 7.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Card 4: System Telemetry (2x2 Gauges + Real Ping Sparkline)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(216.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp)
                    .padding(10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                GridCardHeader("SYSTEM TELEMETRY", R.drawable.ic_layers, primary, accent)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    val bat = telemetry.batteryPct
                    HolographicCircularGauge(
                        label = "BAT",
                        valueText = bat?.let { "$it%" } ?: "--",
                        fraction = (bat ?: 0) / 100f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = bat != null && bat <= 15,
                        size = 64.dp
                    )
                    val tmp = telemetry.tempC
                    HolographicCircularGauge(
                        label = "TMP",
                        valueText = tmp?.let { "${it.toInt()}°C" } ?: "--",
                        fraction = if (tmp != null) ((tmp - 20f) / 40f).coerceIn(0.05f, 1f) else 0f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = tmp != null && tmp >= 40f,
                        size = 64.dp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    val ram = telemetry.ramUsedPct
                    HolographicCircularGauge(
                        label = "RAM",
                        valueText = ram?.let { "$it%" } ?: "--",
                        fraction = (ram ?: 0) / 100f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = ram != null && ram >= 88,
                        size = 64.dp
                    )
                    val ping = telemetry.pingMs
                    HolographicCircularGauge(
                        label = "PING",
                        valueText = ping?.let { "${it}ms" } ?: "--",
                        fraction = if (ping != null) (1f - (ping / 300f)).coerceIn(0.08f, 1f) else 0f,
                        primary = primary,
                        secondary = secondary,
                        isAlert = ping != null && ping >= 180,
                        size = 64.dp
                    )
                }
                // Real rolling ping sparkline
                Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
                    val hist = telemetry.pingHistory
                    if (hist.size >= 2) {
                        val maxP = (hist.maxOrNull() ?: 100).coerceAtLeast(30).toFloat()
                        val path = Path()
                        hist.forEachIndexed { idx, v ->
                            val x = size.width * (idx.toFloat() / (hist.size - 1))
                            val y = size.height * (1f - (v / maxP).coerceIn(0.05f, 0.95f))
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, Brush.horizontalGradient(listOf(primary, secondary)), style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round))
                    } else {
                        drawLine(primary.copy(alpha = 0.25f), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx())
                    }
                }
            }
        }

        // Row 3: COMMUNICATION HUD + MISSION STATUS
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card 5: Communication HUD (real VenomNotificationListenerService stream)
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
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x55122640))
                            .border(1.dp, primary.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_shield),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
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
                            Box(
                                Modifier.size(5.dp).clip(CircleShape)
                                    .background(if (comm.isAvailable) Color(0xFF10F5A0) else Color(0xFF64748B))
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (comm.isAvailable) comm.appLabel else comm.statusText,
                                color = Color(0xFF9EB8D4),
                                fontSize = 8.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x44061528))
                        .border(0.75.dp, primary.copy(alpha = 0.30f), RoundedCornerShape(8.dp))
                        .padding(8.dp)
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
                HolographicOscilloscopeWave(
                    primary = primary,
                    secondary = secondary,
                    phase = wavePhase,
                    voiceLevelProvider = voiceLevelProvider
                )
            }

            // Card 6: Mission Status (real live tool execution steps)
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0x44061528))
                                .border(0.75.dp, stepCol.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                                .padding(horizontal = 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .border(1.4.dp, stepCol, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (step.state == JarvisMissionState.DONE) {
                                    Icon(painterResource(R.drawable.ic_check), null, tint = stepCol, modifier = Modifier.size(12.dp))
                                } else {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(stepCol.copy(alpha = 0.85f)))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$stateTag ${step.label}",
                                    color = Color(0xFFF4F9FF),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0x33FFFFFF))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(step.progress.coerceIn(0f, 1f))
                                            .height(3.dp)
                                            .background(Brush.horizontalGradient(listOf(primary, stepCol)))
                                    )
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(12.dp)
        )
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
        Box(
            modifier = Modifier
                .width(16.dp)
                .height(2.dp)
                .background(primary.copy(alpha = 0.55f))
        )
    }
}

/**
 * Compact floating holographic result card used for HOLOGRAPHIC_PANEL / DYNAMIC_CAPSULE / CORNER_HUD
 * auto-display modes over any Android app. Zero unnecessary action buttons.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisHudCardSurface(
    card: JarvisHudCardData,
    config: JarvisHudConfig,
    theme: JarvisHudThemePreset,
    voiceLevelProvider: () -> Float,
    fadeProgressProvider: () -> Float = { 1f },
    onOpenUrl: (String) -> Unit = {},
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
    val isCapsule = config.displayMode == JarvisHudDisplayMode.DYNAMIC_CAPSULE

    Box(
        modifier = modifier
            .fillMaxWidth()
            .jarvisGlassFrame(
                primary = primary,
                secondary = secondary,
                accent = accent,
                glassColor = glassColor,
                glassOpacity = config.glassOpacity,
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
            .clickable(enabled = card.primaryUrl.isNotBlank()) { onOpenUrl(card.primaryUrl) }
            .padding(horizontal = 14.dp, vertical = if (isCapsule) 9.dp else 12.dp)
    ) {
        if (isCapsule) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArcReactorVEmblemCore(
                    size = 34.dp,
                    primary = primary,
                    secondary = secondary,
                    accent = accent,
                    rotationAngleDeg = angle,
                    pulse = pulse,
                    showAzimuthDials = false,
                    showParticles = false,
                    voiceLevelProvider = voiceLevelProvider
                )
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
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Dismiss",
                    tint = Color(0xFFC5D8EC),
                    modifier = Modifier.size(16.dp).clickable { onDismiss() }
                )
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
                    Box(
                        modifier = Modifier.size(20.dp).clip(CircleShape).clickable { onTogglePin() },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.size(6.dp).clip(CircleShape)
                                .border(1.dp, if (card.isPinned) primary else Color(0x66B6CADF), CircleShape)
                                .background(if (card.isPinned) primary else Color.Transparent)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Dismiss",
                        tint = Color(0xFFC5D8EC),
                        modifier = Modifier.size(15.dp).clickable { onDismiss() }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (card.type) {
                        JarvisHudCardType.LOCATION -> HolographicEarthGlobe3D(64.dp, primary, secondary, accent, angle * 0.6f, pulse, card.latitude, card.longitude, showRadarSweep = true)
                        JarvisHudCardType.WEB_SEARCH -> IsometricAiChip3D(52.dp, primary, secondary, accent, pulse)
                        JarvisHudCardType.WEATHER -> HolographicWeatherRainGlyph(JarvisWeatherKind.RAIN, 48.dp, primary, secondary, sweep * 2f * PI.toFloat() * 3f)
                        else -> ArcReactorVEmblemCore(48.dp, primary, secondary, accent, angle, pulse, showAzimuthDials = false, showParticles = false, voiceLevelProvider = voiceLevelProvider)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(card.title, color = Color(0xFFF4F9FF), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (card.subtitle.isNotBlank()) {
                            Text(card.subtitle, color = accent, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (card.body.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(card.body, color = Color(0xFFC7DAED), fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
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
