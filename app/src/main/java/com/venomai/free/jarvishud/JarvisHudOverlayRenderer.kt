package com.venomai.free.jarvishud

import android.graphics.Bitmap
import android.text.format.DateFormat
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.ExactLocationCardState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI

/**
 * Dynamic RPM rotation driver:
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
    val inf = rememberInfiniteTransition(label = "jarvis_osc_v2")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val sweep by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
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
 * SCREEN 1 — FULL-SCREEN FLOATING JARVIS HUD V2.
 * - Deep smoked obsidian stage (#02060F, 0.88–0.95 alpha) preventing home-screen icon bleed.
 * - NO circular mic button — full-width glow-halo mirror-symmetrical audio waveform.
 * - Curved smoked-glass telemetry brackets with real Battery, Temp, RAM (GB+%), Storage (GB+%),
 *   Network + Ping, and Device/Android OS version.
 * - Realistic Web Intelligence with real `og:image`/Wikipedia thumbnails + clickable Sources.
 * - Smooth dot-matrix 3D Earth globe with angled glowing leader line to GPS coordinates.
 * - Night-aware Weather hologram + live local Digital Clock & Date.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    onMicPortalClick: () -> Unit, // kept for backward compatibility (unused — NO mic button in V2)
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

    val backdropTop = Color(0xFF02060F).copy(alpha = 0.94f)
    val backdropMid = Color(0xFF050E1F).copy(alpha = 0.89f)
    val backdropBot = Color(0xFF02060F).copy(alpha = 0.95f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(backdropTop, backdropMid, backdropBot)))
            .drawBehind {
                // Subtle cyan & violet ambient radial depth pools on smoked obsidian stage
                drawCircle(
                    Brush.radialGradient(listOf(primary.copy(alpha = 0.14f), Color.Transparent)),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.18f, size.height * 0.24f)
                )
                drawCircle(
                    Brush.radialGradient(listOf(secondary.copy(alpha = 0.14f), Color.Transparent)),
                    radius = size.width * 0.76f,
                    center = Offset(size.width * 0.85f, size.height * 0.74f)
                )
                // Crisp outer hairline frame
                drawRect(
                    Brush.verticalGradient(listOf(primary.copy(alpha = 0.28f), secondary.copy(alpha = 0.22f), primary.copy(alpha = 0.24f))),
                    style = Stroke(1.dp.toPx())
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // A. TOP STATUS CAPSULE + minimal digital clock strip
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jarvisGlassFrame(
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            glassColor = glassColor,
                            glassOpacity = config.glassOpacity.coerceAtLeast(0.86f),
                            cutCornerDp = 22.dp,
                            drawBrackets = false
                        )
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (config.arcReactorFxEnabled) {
                        ArcReactorVEmblemCore(
                            size = 36.dp,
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
                        LightweightReactorDot(size = 32.dp, primary = primary, secondary = secondary, pulse = pulse)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.width(88.dp)) {
                        Text(
                            text = "VENOM AI",
                            color = Color(0xFFF4F9FF),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = phase.label,
                            color = accent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    DualChannelVoiceWaveform(
                        primary = primary,
                        secondary = secondary,
                        phase = wavePhase,
                        barCount = 24,
                        height = 26.dp,
                        voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.22f }),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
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

                // Minimal Live Local Clock + Date + Device Spec Tag (never crowds header icons)
                Spacer(modifier = Modifier.height(5.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$clockText  •  $dateText",
                        color = accent.copy(alpha = 0.88f),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    val devLine = listOf(telemetry.deviceModel, telemetry.androidVersion)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    if (devLine.isNotBlank()) {
                        Text(
                            text = devLine,
                            color = Color(0xFF8AA8C7),
                            fontSize = 8.5.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }

            // B. CENTRAL 3D V-SHAPED ARC REACTOR (respects config.arcReactorFxEnabled — PR #36 Bug #2 fix!)
            if (config.arcReactorFxEnabled) {
                ArcReactorVEmblemCore(
                    size = 186.dp,
                    primary = primary,
                    secondary = secondary,
                    accent = accent,
                    rotationAngleDeg = reactorAngle,
                    pulse = pulse,
                    showAzimuthDials = config.scanlineAndBracketsEnabled,
                    showParticles = config.particlesEnabled,
                    voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.22f })
                )
            } else {
                LightweightReactorDot(
                    size = 112.dp,
                    primary = primary,
                    secondary = secondary,
                    pulse = pulse
                )
            }

            // C. WEB INTELLIGENCE / RESPONSE CARD (Real thumbnail + full readable summary + clickable Sources)
            if (displayCard != null && config.isCardTypeEnabled(displayCard.type)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jarvisGlassFrame(
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            glassColor = glassColor,
                            glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                            cutCornerDp = 16.dp,
                            drawBrackets = config.scanlineAndBracketsEnabled,
                            scanSweep = if (config.scanlineAndBracketsEnabled) sweep else -1f
                        )
                        .clickable { webExpanded = !webExpanded }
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
                                    .size(68.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, primary.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x66061326))
                                    .border(0.8.dp, primary.copy(alpha = 0.38f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                IsometricAiChip3D(48.dp, primary, secondary, accent, pulse)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayCard.title,
                                color = Color(0xFFF4F9FF),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = if (webExpanded) 3 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            if (displayCard.body.isNotBlank()) {
                                Text(
                                    text = displayCard.body,
                                    color = Color(0xFFD1E2F4),
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    maxLines = if (webExpanded) 10 else 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Clickable verified Source chips
                    if (displayCard.sources.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            displayCard.sources.take(4).forEach { src ->
                                val dom = JarvisHudCardClassifier.extractDomain(src.url).ifBlank { src.title.take(20) }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(secondary.copy(alpha = 0.18f))
                                        .border(0.8.dp, primary.copy(alpha = 0.50f), RoundedCornerShape(999.dp))
                                        .clickable { onOpenUrl(src.url) }
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(painterResource(R.drawable.ic_external_link), null, tint = accent, modifier = Modifier.size(10.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(dom, color = Color(0xFFF0F7FF), fontSize = 9.5.sp, maxLines = 1)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = displayCard.subtitle.ifBlank { displayCard.tag },
                            color = Color(0xFF93ADC9),
                            fontSize = 8.5.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (displayCard.isLiveIndicator) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFFFFB300)))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "LIVE INTELLIGENCE",
                                color = Color(0xFFFFB300),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // D & E. 3D DOT-MATRIX GLOBE + CURVED SMOKED-GLASS REAL SYSTEM DIAGNOSTICS BRACKETS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Left smoked-glass curved bracket: Battery + Temp + Storage
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .jarvisGlassFrame(
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            glassColor = glassColor,
                            glassOpacity = 0.88f,
                            cutCornerDp = 12.dp,
                            drawBrackets = false
                        )
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    DiagnosticBarMetric(
                        label = if (telemetry.isCharging) "BAT ⚡" else "BATTERY",
                        valueText = telemetry.batteryPct?.let { "$it%" } ?: "--",
                        fraction = (telemetry.batteryPct ?: 0) / 100f,
                        primary = if (telemetry.isBatteryAlert) Color(0xFFFFB300) else primary,
                        secondary = secondary
                    )
                    DiagnosticBarMetric(
                        label = "TEMP",
                        valueText = telemetry.tempC?.let { "${it.toInt()}°C" } ?: "--",
                        fraction = telemetry.tempC?.let { ((it - 20f) / 40f).coerceIn(0.05f, 1f) } ?: 0f,
                        primary = if (telemetry.isTempAlert) Color(0xFFFFB300) else primary,
                        secondary = secondary
                    )
                    DiagnosticBarMetric(
                        label = "STORAGE",
                        valueText = if (telemetry.storageUsedGb != null && telemetry.storageTotalGb != null) {
                            "${telemetry.storageUsedPct ?: 0}% • ${JarvisHudCardClassifier.formatGb(telemetry.storageFreeGb ?: 0f)} free"
                        } else "--",
                        fraction = (telemetry.storageUsedPct ?: 0) / 100f,
                        primary = if (telemetry.isStorageAlert) Color(0xFFFFB300) else accent,
                        secondary = secondary
                    )
                }

                // Center smooth dot-matrix 3D Earth Globe + angled glowing leader line to GPS readout
                val loc = location
                val locLat = loc?.latitude
                val locLon = loc?.longitude
                Column(
                    modifier = Modifier
                        .weight(1.18f)
                        .clickable(enabled = loc?.mapsUrl?.isNotBlank() == true) {
                            loc?.mapsUrl?.let(onOpenUrl)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        HolographicEarthGlobe3D(
                            size = 136.dp,
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            rotationDeg = reactorAngle * 0.42f,
                            pulse = pulse,
                            targetLat = locLat,
                            targetLon = locLon,
                            showRadarSweep = true
                        )
                        // Angled glowing leader tick indicating live GPS lock
                        Canvas(modifier = Modifier.size(136.dp)) {
                            val start = Offset(size.width * 0.50f, size.height * 0.48f)
                            val elbow = Offset(size.width * 0.72f, size.height * 0.86f)
                            val end = Offset(size.width * 0.96f, size.height * 0.86f)
                            drawLine(accent.copy(alpha = 0.75f), start, elbow, 1.dp.toPx(), StrokeCap.Round)
                            drawLine(primary.copy(alpha = 0.85f), elbow, end, 1.dp.toPx(), StrokeCap.Round)
                        }
                    }
                    val locTitle = when {
                        loc != null && loc.village.isNotBlank() && loc.city.isNotBlank() && !loc.village.equals(loc.city, true) ->
                            "${loc.village}, ${loc.city}".uppercase()
                        loc != null && loc.city.isNotBlank() && loc.state.isNotBlank() ->
                            "${loc.city}, ${loc.state}".uppercase()
                        loc != null && loc.formattedLocation.isNotBlank() -> loc.formattedLocation.uppercase()
                        else -> "GPS STANDBY"
                    }
                    Text(
                        text = locTitle,
                        color = Color(0xFFF4F9FF),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (locLat != null && locLon != null) {
                            JarvisHudCardClassifier.formatCoordinates(locLat, locLon)
                        } else "Awaiting GPS fix",
                        color = accent.copy(alpha = 0.86f),
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                // Right smoked-glass curved bracket: RAM (GB + %) + Network + Ping sparkline
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .jarvisGlassFrame(
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            glassColor = glassColor,
                            glassOpacity = 0.88f,
                            cutCornerDp = 12.dp,
                            drawBrackets = false
                        )
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    DiagnosticBarMetric(
                        label = "RAM",
                        valueText = if (telemetry.ramUsedGb != null && telemetry.ramTotalGb != null) {
                            "${telemetry.ramUsedPct ?: 0}% (${String.format(Locale.US, "%.1f/%.1fG", telemetry.ramUsedGb, telemetry.ramTotalGb)})"
                        } else telemetry.ramUsedPct?.let { "$it%" } ?: "--",
                        fraction = (telemetry.ramUsedPct ?: 0) / 100f,
                        primary = if (telemetry.isRamAlert) Color(0xFFFFB300) else primary,
                        secondary = secondary
                    )
                    Column {
                        Text(
                            text = "NETWORK",
                            color = Color(0xFF8FB0CE),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = telemetry.networkLabel.uppercase(Locale.ENGLISH),
                            color = if (telemetry.networkLabel.equals("Offline", true)) Color(0xFFFF4D6D) else Color(0xFFF4F9FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                    }
                    Column {
                        Text(
                            text = "PING ${telemetry.pingMs?.let { "${it}ms" } ?: "--"}",
                            color = if ((telemetry.pingMs ?: 0) >= 180) Color(0xFFFFB300) else accent,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(Modifier.height(2.dp))
                        PingSparklineCanvas(telemetry.pingHistory, primary, secondary, Modifier.fillMaxWidth().height(16.dp))
                    }
                }
            }

            // F. NIGHT-AWARE WEATHER HOLOGRAM CAPSULE (clean vertical divider before 4 hourly slots)
            if (config.showWeatherCards) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jarvisGlassFrame(
                            primary = primary,
                            secondary = secondary,
                            accent = accent,
                            glassColor = glassColor,
                            glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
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
                        phase = wavePhase,
                        isNight = weather.isNight
                    )
                    Column(modifier = Modifier.width(78.dp)) {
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
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // Clean vertical divider before hourly strip
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, primary.copy(alpha = 0.55f), Color.Transparent)))
                    )
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        weather.hourly.take(4).forEach { slot ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(slot.hourLabel, color = Color(0xFF8EA7C2), fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                                Spacer(modifier = Modifier.height(1.dp))
                                HolographicWeatherRainGlyph(slot.kind, 18.dp, primary, secondary, wavePhase, isNight = slot.isNight)
                                Text("${slot.tempC}°", color = Color(0xFFF4F9FF), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }

            // G. BOTTOM SEAMLESS FULL-WIDTH GLOW-HALO WAVEFORM (NO MIC BUTTON!)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MirrorGlowVoiceWaveform(
                    primary = primary,
                    secondary = secondary,
                    phase = wavePhase,
                    barCount = 44,
                    height = 50.dp,
                    voiceLevelProvider = if (config.voiceSyncedGlowEnabled) voiceLevelProvider else ({ 0.20f })
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = phase.label,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

@Composable
private fun LightweightReactorDot(
    size: androidx.compose.ui.unit.Dp,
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
        Text(
            text = label,
            color = Color(0xFF8FB0CE),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        Text(
            text = valueText,
            color = Color(0xFFF4F9FF),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x33FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(3.dp)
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
            drawPath(path, Brush.horizontalGradient(listOf(primary, secondary)), style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round))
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
                    .height(222.dp)
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, glassOpacity, cutCornerDp = 12.dp, scanSweep = sweep)
                    .clickable(enabled = wi?.primaryUrl?.isNotBlank() == true) { wi?.primaryUrl?.let(onOpenUrl) }
                    .padding(10.dp)
            ) {
                GridCardHeader("WEB INTELLIGENCE", R.drawable.ic_spark, primary, accent)
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val bmp = gridThumb
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = wi?.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).border(0.8.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        )
                    } else {
                        IsometricAiChip3D(44.dp, primary, secondary, accent, pulse)
                    }
                    Text(
                        text = wi?.title?.uppercase() ?: "AWAITING SEARCH",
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
                    .height(222.dp)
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

        // Row 2: LOCATION RADAR + SYSTEM TELEMETRY (2x2 Gauges + Storage/Ping)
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
 * - PR #36 Bug #1 fix: uses real `weatherSnapshot.kind` & `weatherSnapshot.isNight` instead of hardcoded RAIN!
 * - Tapping the minimized capsule restores FULL_SCREEN_JARVIS without overwriting saved preferences!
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
        config.displayMode == JarvisHudDisplayMode.FULL_SCREEN_JARVIS // minimized runtime capsule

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
                                contentScale = ContentScale.Crop,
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
