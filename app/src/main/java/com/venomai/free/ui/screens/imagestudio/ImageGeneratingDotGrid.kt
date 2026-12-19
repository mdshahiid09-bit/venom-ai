package com.venomai.free.ui.screens.imagestudio

import android.provider.Settings
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.sin

/**
 * Original Venom AI dot-grid wave animation for active image generation.
 * Uses ONE rememberInfiniteTransition phase value (<600 dots, zero per-dot state).
 * Shows real elapsed timer pill (NEVER fake percentages!).
 */
@Composable
fun ImageGeneratingDotGrid(
    stageText: String?,
    realPercent: Int? = null,
    aspectRatio: Float = 1f,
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

    var elapsedSec by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            elapsedSec++
        }
    }
    val elapsedText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

    val phase by if (animationsEnabled) {
        rememberInfiniteTransition(label = "dotGridWave").animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dotWavePhase"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    val displayedStage = stageText?.trim()?.takeIf { it.isNotBlank() } ?: "Generating image..."

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Crossfade(
            targetState = displayedStage,
            animationSpec = tween(durationMillis = if (animationsEnabled) 200 else 0),
            label = "imgStageCrossfade"
        ) { txt ->
            Text(
                text = txt,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                ),
                color = Color(0xA6FFFFFF),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio.coerceIn(0.65f, 1.8f))
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0x0DFFFFFF))
                .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(20.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cols = 20
                val rows = (cols / aspectRatio.coerceIn(0.65f, 1.8f)).toInt().coerceIn(12, 24)
                val stepX = size.width / (cols + 1)
                val stepY = size.height / (rows + 1)
                val baseRadius = 1.7.dp.toPx()
                val accent = Color(0xFF60A5FA)
                val progressFrac = realPercent?.coerceIn(0, 100)?.div(100f)

                for (r in 1..rows) {
                    for (c in 1..cols) {
                        val x = c * stepX
                        val y = r * stepY
                        val diag = (r + c) * 0.42f
                        val wave = ((sin((phase - diag).toDouble()).toFloat()) + 1f) * 0.5f
                        val alpha = if (progressFrac != null) {
                            val cellPos = ((r - 1) * cols + (c - 1)).toFloat() / (rows * cols).toFloat()
                            if (cellPos <= progressFrac) 0.55f + 0.35f * wave else 0.12f + 0.08f * wave
                        } else {
                            0.14f + 0.62f * wave
                        }
                        val rad = baseRadius * (0.85f + 0.55f * wave)
                        drawCircle(
                            color = accent.copy(alpha = alpha),
                            radius = rad,
                            center = Offset(x, y)
                        )
                    }
                }
            }

            // Bottom-right pill: real percent if provided, else live elapsed timer (never fake!)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color(0xB80B0F17))
                    .border(1.dp, Color(0x24FFFFFF), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (realPercent != null) "${realPercent.coerceIn(0, 100)}%" else elapsedText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    ),
                    color = Color(0xEBFFFFFF),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
