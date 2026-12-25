package com.venomai.free.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.AgyVoiceTranscribeState
import com.venomai.free.taskagent.AgyVoiceTranscribeUtils
import com.venomai.free.taskagent.TranscribePhase
import com.venomai.free.ui.theme.VenomColors

/**
 * Gemini-style floating recording pill bar sliding smoothly above the Tasks composer:
 * - 7 reactive waveform bars driven strictly by real mic onRmsChanged amplitude
 * - Auto-scrolling live partial transcript preview + compact timer (0:04)
 * - Right actions: Cancel (✕), Stop & Insert (■), Send (↑)
 * - Adapts live to System | Light | Dark theme tokens, ZERO triangles.
 */
@Composable
fun AgyVoiceTranscribePill(
    state: AgyVoiceTranscribeState,
    onCancel: () -> Unit,
    onStopAndInsert: () -> Unit,
    onSendDirect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = state.phase != TranscribePhase.IDLE
    val isPolishing = state.phase == TranscribePhase.POLISHING
    val previewScroll = rememberScrollState()
    val liveText = state.fullTranscript

    LaunchedEffect(liveText) {
        if (liveText.isNotEmpty()) {
            previewScroll.animateScrollTo(previewScroll.maxValue)
        }
    }

    val polishPulse by rememberInfiniteTransition(label = "polishPulse").animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "polishAlpha"
    )

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
        exit = slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(180)) + fadeOut(tween(150)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ClayColors.SurfaceWhite)
                .border(
                    width = 1.dp,
                    color = VenomColors.CyanAccent.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(24.dp)
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Real 7-bar reactive waveform (zero fake motion when quiet/muted)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.height(22.dp)
            ) {
                state.waveformLevels.take(7).forEachIndexed { idx, level ->
                    val targetHeight by animateDpAsState(
                        targetValue = (4f + (level.coerceIn(0f, 1f) * 18f)).dp,
                        animationSpec = tween(durationMillis = 80),
                        label = "wfBar_$idx"
                    )
                    val barColor = if (isPolishing) {
                        VenomColors.VioletAccent.copy(alpha = polishPulse)
                    } else {
                        VenomColors.CyanAccent
                    }
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(targetHeight)
                            .clip(CircleShape)
                            .background(barColor)
                    )
                }
            }

            // Live transcript preview + compact timer
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (isPolishing) {
                    Text(
                        text = "Polishing prompt...",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alpha(polishPulse)
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(previewScroll),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = liveText.ifBlank { state.errorMessage ?: "Listening..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (liveText.isNotBlank()) VenomColors.TextPrimary else VenomColors.TextMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Text(
                    text = AgyVoiceTranscribeUtils.formatTimer(state.elapsedSec),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    ),
                    color = VenomColors.TextMuted
                )
            }

            // ✕ Cancel
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(ClayColors.SurfaceSoft)
                    .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Cancel recording",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }

            // ■ Stop & insert clean English prompt into composer
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(VenomColors.AmberAccent.copy(alpha = if (isPolishing) 0.08f else 0.16f))
                    .border(1.dp, VenomColors.AmberAccent.copy(alpha = 0.42f), CircleShape)
                    .clickable(enabled = !isPolishing, onClick = onStopAndInsert),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_stop_squircle),
                    contentDescription = "Stop and insert prompt",
                    tint = VenomColors.AmberAccent,
                    modifier = Modifier.size(12.dp)
                )
            }

            // ↑ Polish and send directly to active Antigravity CLI session
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isPolishing) ClayColors.SurfaceSoft else VenomColors.CyanAccent)
                    .clickable(enabled = !isPolishing, onClick = onSendDirect),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_up_send),
                    contentDescription = "Polish and send prompt",
                    tint = if (isPolishing) VenomColors.TextMuted else VenomColors.onAccent(VenomColors.CyanAccent),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
