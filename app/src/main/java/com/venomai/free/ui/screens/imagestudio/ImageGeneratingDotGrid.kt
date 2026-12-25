package com.venomai.free.ui.screens.imagestudio

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Gemini-style Aurora Shimmer Wave canvas card shown while Antigravity CLI generates an image.
 * - Soft cyan -> blue -> lavender gradient sweep + pulsing sparkle glow (ZERO triangles).
 * - Adapts live to System | Light | Dark theme tokens.
 * - Shows honest real elapsed timer pill (never fake percentages).
 */
@Composable
fun ImageGeneratingDotGrid(
    stageText: String?,
    realPercent: Int? = null,
    aspectRatio: Float = 1f,
    startedAtMs: Long? = null,
    completedImagePath: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val animationsEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }

    val anchorStartMs = remember(startedAtMs) {
        if (startedAtMs != null && startedAtMs > 0L) startedAtMs else System.currentTimeMillis()
    }
    var elapsedSec by remember(anchorStartMs) {
        mutableIntStateOf(
            com.venomai.free.taskagent.AgyModelAndImageHelpers.realElapsedSeconds(
                anchorStartMs,
                System.currentTimeMillis()
            )
        )
    }
    LaunchedEffect(anchorStartMs, completedImagePath) {
        if (completedImagePath != null) return@LaunchedEffect
        while (true) {
            elapsedSec = com.venomai.free.taskagent.AgyModelAndImageHelpers.realElapsedSeconds(
                anchorStartMs,
                System.currentTimeMillis()
            )
            delay(1000L)
        }
    }
    val elapsedText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
    val displayStage = stageText?.trim()?.takeIf { it.isNotBlank() } ?: "Generating image..."

    val completedBitmap = remember(completedImagePath) {
        if (completedImagePath.isNullOrBlank()) null
        else runCatching {
            android.graphics.BitmapFactory.decodeFile(completedImagePath)?.asImageBitmap()
        }.getOrNull()
    }

    val inf = if (animationsEnabled && completedBitmap == null) rememberInfiniteTransition(label = "auroraImage") else null
    val phase by (inf?.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "auroraPhase"
    ) ?: remember { mutableStateOf(0f) })
    val sweep by (inf?.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "auroraSweep"
    ) ?: remember { mutableStateOf(0.5f) })
    val pulse by (inf?.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auroraPulse"
    ) ?: remember { mutableStateOf(1f) })

    val isDark = VenomColors.isDarkMode
    val cyan = VenomColors.CyanAccent
    val blue = VenomColors.VioletAccent
    val lavender = Color(0xFFA78BFA)
    val baseBg = if (isDark) VenomColors.MidnightSurface else ClayColors.SurfaceSoft

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio.coerceIn(0.75f, 1.6f))
            .clip(RoundedCornerShape(22.dp))
            .background(baseBg)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(22.dp))
    ) {
        androidx.compose.animation.Crossfade(
            targetState = completedBitmap,
            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            label = "imagePlaceholderSwap"
        ) { bmp ->
            if (bmp != null) {
                androidx.compose.foundation.Image(
                    bitmap = bmp,
                    contentDescription = displayStage,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val alphaScale = if (isDark) 0.30f else 0.24f

                        val c1 = Offset(w * (0.28f + 0.18f * cos(phase)), h * (0.32f + 0.16f * sin(phase)))
                        val c2 = Offset(w * (0.72f + 0.16f * sin(phase)), h * (0.65f + 0.18f * cos(phase)))
                        val c3 = Offset(w * (0.50f + 0.20f * cos(phase + 2.1f)), h * (0.48f + 0.20f * sin(phase + 1.4f)))

                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(cyan.copy(alpha = alphaScale), Color.Transparent),
                                center = c1,
                                radius = w * 0.72f
                            ),
                            center = c1,
                            radius = w * 0.72f
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(lavender.copy(alpha = alphaScale), Color.Transparent),
                                center = c2,
                                radius = w * 0.76f
                            ),
                            center = c2,
                            radius = w * 0.76f
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(blue.copy(alpha = alphaScale * 0.9f), Color.Transparent),
                                center = c3,
                                radius = w * 0.65f
                            ),
                            center = c3,
                            radius = w * 0.65f
                        )

                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = if (isDark) 0.08f else 0.34f),
                                    cyan.copy(alpha = if (isDark) 0.10f else 0.14f),
                                    Color.Transparent
                                ),
                                start = Offset(w * (sweep - 0.35f), 0f),
                                end = Offset(w * (sweep + 0.35f), h)
                            )
                        )
                    }

                    // Center pulsing glow + honest real `agy` step status label
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .scale(0.92f + 0.12f * pulse)
                                .clip(CircleShape)
                                .background(ClayColors.SurfaceWhite.copy(alpha = if (isDark) 0.42f else 0.78f))
                                .border(1.dp, cyan.copy(alpha = 0.40f * pulse), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_spark_dot),
                                contentDescription = null,
                                tint = cyan.copy(alpha = pulse),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Text(
                            text = displayStage,
                            style = MaterialTheme.typography.labelLarge,
                            color = VenomColors.TextPrimary.copy(alpha = 0.80f + 0.20f * pulse),
                            fontWeight = FontWeight.Medium,
                            maxLines = 2
                        )
                    }

                    // Bottom-right elapsed timer pill (strictly real elapsed time — zero fake %)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .clip(CircleShape)
                            .background(ClayColors.SurfaceWhite.copy(alpha = if (isDark) 0.74f else 0.88f))
                            .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = elapsedText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            ),
                            color = VenomColors.TextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
