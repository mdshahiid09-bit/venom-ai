package com.venomai.free.settings.overlay

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.overlay.edge.EdgeAnimationStyle
import com.venomai.free.overlay.edge.EdgeGlowDirection
import com.venomai.free.overlay.edge.EdgeStyleRegistry
import com.venomai.free.overlay.edge.EdgeVisionOverlayController
import com.venomai.free.overlay.edge.EdgeVisionRepository
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val STUDIO_COLOR_SWATCHES: List<Pair<String, Long>> = listOf(
    "Cyan" to 0xFF00E5FFL,
    "Electric Blue" to 0xFF2979FFL,
    "Neon Green" to 0xFF39FF14L,
    "Crimson" to 0xFFFF1744L,
    "Violet" to 0xFF7C4DFFL,
    "Magenta" to 0xFFE040FBL,
    "Solar Gold" to 0xFFFFD600L,
    "Sunset Orange" to 0xFFFF6D00L,
    "Ice White" to 0xFFFFFFFFL
)

/**
 * Dedicated Screen Vision Glow Studio — 20 futuristic 4-side screen edge animations,
 * deep customization (corner radius, direction, multi-color gradient, thickness, speed, glow),
 * and triggers for AI Screen Vision + optional Hey Venom / Voice Listening.
 * 100% FREE across all plans (FREE / PRO / MAX).
 */
@Composable
fun ScreenVisionGlowStudioScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { EdgeVisionRepository.init(context) }

    val settings by EdgeVisionRepository.settingsFlow.collectAsState()
    val activeStyle = EdgeStyleRegistry.getOrDefault(settings.activeStyleId)
    val hasOverlayPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    SectionScaffold(
        title = "Screen Vision Glow Studio",
        subtitle = "${EdgeStyleRegistry.styles.size} FREE 4-side animations when Venom AI watches your screen",
        onBack = onBack
    ) {
        // 1. Hero Status & Master Controls Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Screen Vision Glow",
                            style = MaterialTheme.typography.titleMedium,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.18f))
                                .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "FREE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.EmeraldAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Active: ${activeStyle.name} (${activeStyle.motionMode.label})",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { enabled ->
                        EdgeVisionRepository.update(context) { it.copy(enabled = enabled) }
                        if (enabled) {
                            val ok = EdgeVisionOverlayController.show(context, durationMs = 4500L, forceShow = true)
                            onShowMessage(
                                if (ok) "Screen Vision 4-side neon glow enabled!"
                                else "Screen Vision Glow enabled — grant 'Display over other apps' permission to see it."
                            )
                        } else {
                            EdgeVisionOverlayController.hide()
                            onShowMessage("Screen Vision Glow turned OFF.")
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            if (!hasOverlayPerm) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, VenomColors.AmberAccent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = VenomColors.AmberAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Grant 'Display Over Other Apps' Permission", color = VenomColors.AmberAccent, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = {
                    val ok = EdgeVisionOverlayController.show(context, durationMs = 4500L, forceShow = true)
                    onShowMessage(
                        if (ok) "Live previewing ${activeStyle.name} around your screen!"
                        else "Enable 'Display over other apps' permission first."
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_spark),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Live Full-Screen Preview", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }

        // 2. Triggers Card (Screen Vision + Optional Hey Venom / Voice Listening)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.45f)
        ) {
            Text(
                text = "Activation Triggers",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Always glows automatically whenever Venom AI watches your screen (screen dekho, screen action, or screenshot).",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Also Glow on Hey Venom / Voice Listening",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Optional: show edge glow when wake word or voice session activates",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.triggerOnVoiceListening,
                    onCheckedChange = { on ->
                        EdgeVisionRepository.update(context) { it.copy(triggerOnVoiceListening = on) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.CyanAccent
                    )
                )
            }
        }

        // 3. 20 FREE Animation Styles Catalog
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.5f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${EdgeStyleRegistry.styles.size} Free Glow Styles",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Tap any style to apply & preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CyanAccent
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            val chunked = EdgeStyleRegistry.styles.chunked(2)
            chunked.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { style ->
                        StudioStyleCard(
                            style = style,
                            selected = settings.activeStyleId == style.id,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                EdgeVisionRepository.update(context) {
                                    it.copy(
                                        activeStyleId = style.id,
                                        customPrimaryHex = null,
                                        customSecondaryHex = null,
                                        customTertiaryHex = null
                                    )
                                }
                                EdgeVisionOverlayController.show(context, durationMs = 3800L, overrideStyleId = style.id)
                                onShowMessage("Applied ${style.name} (${style.motionMode.label})")
                            }
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        // 4. Deep Customization Controls
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.5f)
        ) {
            Text(
                text = "Fine-Tune & Custom Gradient",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Screen Edge Fit & Camera Options (Default: Clean Equal 4-Side)
            Text("Screen Edge Fit", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notch Curve Dip",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "OFF = Clean equal 4-side rectangle (best for all phones)",
                        fontSize = 10.sp,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.notchCurveEnabled,
                    onCheckedChange = { on ->
                        EdgeVisionRepository.update(context) { it.copy(notchCurveEnabled = on) }
                        EdgeVisionOverlayController.show(context, durationMs = 3000L, forceShow = true)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.CyanAccent
                    )
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Camera Cutout Halo Ring",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Optional synced neon ring around punch-hole cameras",
                        fontSize = 10.sp,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.cameraHaloSyncEnabled,
                    onCheckedChange = { on ->
                        EdgeVisionRepository.update(context) { it.copy(cameraHaloSyncEnabled = on) }
                        EdgeVisionOverlayController.show(context, durationMs = 3000L, forceShow = true)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.CyanAccent
                    )
                )
            }
            Spacer(modifier = Modifier.height(14.dp))

            // Speed Preset Chips (Lazy / Calm / Smooth / Fast)
            Text("Animation Mood & Speed", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val speedPresets = listOf(
                    "Lazy" to 0.35f,
                    "Calm" to 0.65f,
                    "Smooth" to 1.0f,
                    "Fast" to 1.8f
                )
                speedPresets.forEach { (presetLabel, presetVal) ->
                    val isSel = kotlin.math.abs(settings.speedMultiplier - presetVal) < 0.1f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (isSel) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                EdgeVisionRepository.update(context) { it.copy(speedMultiplier = presetVal) }
                                EdgeVisionOverlayController.show(context, durationMs = 3600L, forceShow = true)
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = presetLabel,
                            fontSize = 11.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) VenomColors.CyanAccent else VenomColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            // Direction Picker
            Text("Animation Direction", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EdgeGlowDirection.entries.forEach { dir ->
                    val isSel = settings.direction == dir
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (isSel) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                EdgeVisionRepository.update(context) { it.copy(direction = dir) }
                                EdgeVisionOverlayController.show(context, durationMs = 2600L)
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = dir.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) VenomColors.CyanAccent else VenomColors.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            StudioSliderRow(
                label = "Border Thickness",
                valueText = "${String.format("%.1f", settings.thicknessDp)} dp",
                value = settings.thicknessDp,
                range = 2f..10f,
                onValueChange = { v -> EdgeVisionRepository.update(context) { it.copy(thicknessDp = v) } }
            )
            StudioSliderRow(
                label = "Animation Speed (Fine-Tune)",
                valueText = "${String.format("%.2f", settings.speedMultiplier)}x",
                value = settings.speedMultiplier,
                range = 0.2f..2.5f,
                onValueChange = { v -> EdgeVisionRepository.update(context) { it.copy(speedMultiplier = v) } }
            )
            StudioSliderRow(
                label = "Glow Intensity",
                valueText = "${(settings.glowIntensity * 100).roundToInt()}%",
                value = settings.glowIntensity,
                range = 0.1f..1.0f,
                onValueChange = { v -> EdgeVisionRepository.update(context) { it.copy(glowIntensity = v) } }
            )
            val cornerText = if (settings.cornerRadiusOverrideDp < 0f) "Auto (Device)" else "${settings.cornerRadiusOverrideDp.roundToInt()} dp"
            StudioSliderRow(
                label = "Corner Radius",
                valueText = cornerText,
                value = if (settings.cornerRadiusOverrideDp < 0f) 30f else settings.cornerRadiusOverrideDp,
                range = 0f..64f,
                onValueChange = { v -> EdgeVisionRepository.update(context) { it.copy(cornerRadiusOverrideDp = v) } }
            )
            if (settings.cornerRadiusOverrideDp >= 0f) {
                Text(
                    text = "Reset Corner Radius to Auto",
                    fontSize = 11.sp,
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable { EdgeVisionRepository.update(context) { it.copy(cornerRadiusOverrideDp = -1f) } }
                        .padding(vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("Custom Multi-Color Gradient (Optional)", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))

            ColorSwatchStrip(
                title = "Color 1 (Primary)",
                selectedHex = settings.customPrimaryHex,
                onSelect = { hex ->
                    EdgeVisionRepository.update(context) { it.copy(customPrimaryHex = hex) }
                    EdgeVisionOverlayController.show(context, durationMs = 2600L)
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            ColorSwatchStrip(
                title = "Color 2 (Secondary)",
                selectedHex = settings.customSecondaryHex,
                onSelect = { hex ->
                    EdgeVisionRepository.update(context) { it.copy(customSecondaryHex = hex) }
                    EdgeVisionOverlayController.show(context, durationMs = 2600L)
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            ColorSwatchStrip(
                title = "Color 3 (Accent)",
                selectedHex = settings.customTertiaryHex,
                onSelect = { hex ->
                    EdgeVisionRepository.update(context) { it.copy(customTertiaryHex = hex) }
                    EdgeVisionOverlayController.show(context, durationMs = 2600L)
                }
            )

            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = {
                    EdgeVisionRepository.resetToDefault(context)
                    onShowMessage("Screen Vision Glow reset to defaults.")
                },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_refresh),
                    contentDescription = null,
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Reset All to Default", color = VenomColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun StudioStyleCard(
    style: EdgeAnimationStyle,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "mini_${style.id}")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.2831855f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "miniPhase_${style.id}"
    )

    Box(
        modifier = modifier
            .height(94.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.14f) else VenomColors.GlassFill)
            .clickable(onClick = onClick)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val r = maxOf(w, h) * 0.7f
            val brush = Brush.linearGradient(
                colors = style.colors,
                start = Offset(cx + cos(phase) * r, cy + sin(phase) * r),
                end = Offset(cx - cos(phase) * r, cy - sin(phase) * r)
            )
            val strokeW = if (selected) 5.5f else 3f
            val inset = strokeW / 2f + 1f
            drawRoundRect(
                brush = brush,
                topLeft = Offset(inset, inset),
                size = Size((w - inset * 2f).coerceAtLeast(1f), (h - inset * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(32f, 32f),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(11.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = style.motionMode.label.uppercase(),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = style.colors.first()
                )
                if (selected) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = "Selected",
                        tint = VenomColors.EmeraldAccent,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Text(
                        text = "FREE",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.EmeraldAccent
                    )
                }
            }
            Column {
                Text(
                    text = style.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = style.subtitle,
                    fontSize = 10.sp,
                    color = VenomColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
            Text(valueText, style = MaterialTheme.typography.bodySmall, color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = VenomColors.CyanAccent,
                activeTrackColor = VenomColors.CyanAccent
            )
        )
    }
}

@Composable
private fun ColorSwatchStrip(
    title: String,
    selectedHex: Long?,
    onSelect: (Long?) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, fontSize = 11.sp, color = VenomColors.TextSecondary)
            if (selectedHex != null) {
                Text(
                    text = "Clear",
                    fontSize = 11.sp,
                    color = VenomColors.CyanAccent,
                    modifier = Modifier.clickable { onSelect(null) }
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            STUDIO_COLOR_SWATCHES.forEach { (_, hex) ->
                val isSel = selectedHex == hex
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(hex))
                        .border(
                            width = if (isSel) 2.5.dp else 1.dp,
                            color = if (isSel) Color.White else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(hex) }
                )
            }
        }
    }
}
