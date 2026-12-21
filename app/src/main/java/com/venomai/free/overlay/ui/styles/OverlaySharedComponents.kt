package com.venomai.free.overlay.ui.styles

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams
import com.venomai.free.overlay.data.OverlayWaveformType
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun rememberOverlayAnimPhase(speed: Float): Float {
    val transition = rememberInfiniteTransition(label = "overlayPhase")
    val durationMs = (2200f / speed.coerceIn(0.4f, 2.5f)).toInt().coerceIn(700, 5500)
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    return phase
}

/**
 * Provided by VenomOverlayHost so all 11 overlay styles get a working Minimize
 * button without modifying individual style files.
 */
internal val LocalOverlayMinimizeAction = compositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun OverlayDragHandle(color: Color = Color(0x66CBD5E1)) {
    Box(
        modifier = Modifier
            .width(46.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(color)
    )
}

@Composable
internal fun OverlayHeaderRow(
    state: OverlayState,
    primaryColor: Color,
    secondaryColor: Color,
    titleColor: Color,
    subtitleColor: Color,
    phase: Float,
    fontFamily: FontFamily = FontFamily.Default,
    onCloseClicked: () -> Unit
) {
    val rawStatusLabel = when (state) {
        is OverlayState.Listening -> state.statusText
        is OverlayState.Processing -> state.statusText
        is OverlayState.Speaking -> state.statusText
        is OverlayState.Executing -> state.statusText
        is OverlayState.Error -> "Error"
        OverlayState.Idle -> "Ready"
    }.trim()
    val statusLabel = if (rawStatusLabel.isBlank() || rawStatusLabel.equals("Venom AI", ignoreCase = true)) {
        when (state) {
            is OverlayState.Listening -> "Listening"
            is OverlayState.Processing -> "Thinking"
            is OverlayState.Speaking -> "Speaking"
            is OverlayState.Executing -> "Working"
            is OverlayState.Error -> "Error"
            OverlayState.Idle -> "Ready"
        }
    } else {
        rawStatusLabel
    }
    val dotStep = ((phase / (2f * PI.toFloat())) * 4f).toInt() % 4
    val animatedDots = if (state is OverlayState.Listening || state is OverlayState.Processing) {
        ".".repeat(dotStep)
    } else {
        ""
    }
    val cleanStatus = statusLabel.trimEnd('.', '…') + animatedDots

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color(0xFF0A1124))
                .border(1.5.dp, Brush.linearGradient(listOf(primaryColor, secondaryColor)), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.venom_official_logo),
                contentDescription = "Venom AI",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(28.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Venom AI",
                color = titleColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = fontFamily
            )
            Text(
                text = cleanStatus,
                color = subtitleColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = fontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        val minimizeAction = LocalOverlayMinimizeAction.current
        if (minimizeAction != null) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0x22FFFFFF))
                    .border(1.dp, Color(0x44FFFFFF), CircleShape)
                    .clickable { minimizeAction() },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    drawLine(
                        color = titleColor,
                        start = Offset(1.5f, size.height * 0.5f),
                        end = Offset(size.width - 1.5f, size.height * 0.5f),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0x22FFFFFF))
                .border(1.dp, Color(0x44FFFFFF), CircleShape)
                .clickable { onCloseClicked() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_close),
                contentDescription = "Close",
                tint = titleColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
internal fun OverlayCenterAmplitudeWaveform(
    waveformType: OverlayWaveformType,
    leftColor: Color,
    rightColor: Color,
    phase: Float,
    voiceLevelProvider: () -> Float,
    isProcessing: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val amp = if (isProcessing) 0.35f else voiceLevelProvider().coerceIn(0.06f, 1f)

        when (waveformType) {
            OverlayWaveformType.BARS -> {
                val barCount = 26
                val step = w / barCount
                val barW = (step * 0.45f).coerceAtLeast(3f)
                for (i in 0 until barCount) {
                    val norm = abs(i - barCount / 2f) / (barCount / 2f)
                    val envelope = (1f - norm * 0.7f).coerceAtLeast(0.18f)
                    val wave = 0.5f + 0.5f * sin(phase * 2f + i * 0.55f)
                    val barH = ((amp * h * 0.78f * envelope) + (wave * h * 0.16f)).coerceIn(4f, h * 0.92f)
                    val x = i * step + (step - barW) / 2f
                    val color = if (i < barCount / 2) leftColor else rightColor
                    val alpha = (1f - norm * 0.55f).coerceIn(0.25f, 1f)
                    drawRoundRect(
                        color = color.copy(alpha = alpha),
                        topLeft = Offset(x, cy - barH / 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            OverlayWaveformType.LINE -> {
                val path = Path()
                val pts = 48
                for (i in 0..pts) {
                    val t = i.toFloat() / pts
                    val x = t * w
                    val env = sin(t * PI).toFloat()
                    val y = cy + sin(phase * 3f + t * 14f) * (h * 0.38f * amp * env)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(listOf(leftColor, rightColor)),
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                )
            }

            OverlayWaveformType.DOTS -> {
                val count = 20
                val step = w / count
                for (i in 0 until count) {
                    val x = i * step + step / 2f
                    val wave = sin(phase * 2.5f + i * 0.6f)
                    val y = cy + wave * (h * 0.28f * amp)
                    val r = (3.5f + amp * 5.5f).coerceAtMost(9f)
                    val color = if (i < count / 2) leftColor else rightColor
                    drawCircle(color = color.copy(alpha = 0.85f), radius = r, center = Offset(x, y))
                }
            }

            OverlayWaveformType.CIRCULAR -> {
                val baseR = (minOf(w, h) * 0.32f)
                val pulseR = baseR + amp * 10f
                drawCircle(
                    brush = Brush.sweepGradient(listOf(leftColor, rightColor, leftColor)),
                    radius = pulseR,
                    center = Offset(w / 2f, cy),
                    style = Stroke(width = 3.5f)
                )
            }
        }
    }
}

@Composable
internal fun OverlayStateBodySection(
    state: OverlayState,
    params: OverlayRenderParams,
    primaryColor: Color,
    accentColor: Color,
    textColor: Color,
    mutedColor: Color,
    cardBgColor: Color,
    fontFamily: FontFamily = FontFamily.Default
) {
    val hints = params.config.customHints.ifEmpty {
        com.venomai.free.overlay.data.StyleCustomization.DEFAULT_HINTS
    }
    var hintIdx by remember(hints) { mutableIntStateOf(0) }
    LaunchedEffect(hints) {
        while (true) {
            delay(3600L)
            hintIdx = (hintIdx + 1) % hints.size
        }
    }

    var textInput by remember { mutableStateOf("") }

    if (params.isKeyboardMode) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = {
                    Text(
                        "Type command for Venom AI…",
                        color = mutedColor,
                        fontSize = 13.sp,
                        fontFamily = fontFamily
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val trimmed = textInput.trim()
                        if (trimmed.isNotEmpty()) {
                            params.callbacks.onSubmitText(trimmed)
                            textInput = ""
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = primaryColor,
                    unfocusedBorderColor = primaryColor.copy(alpha = 0.45f),
                    focusedTextColor = textColor,
                    unfocusedTextColor = textColor,
                    cursorColor = primaryColor
                ),
                shape = RoundedCornerShape(16.dp)
            )
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(primaryColor, accentColor)))
                    .clickable {
                        val trimmed = textInput.trim()
                        if (trimmed.isNotEmpty()) {
                            params.callbacks.onSubmitText(trimmed)
                            textInput = ""
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_send),
                    contentDescription = "Send",
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    when (state) {
        is OverlayState.Listening -> {
            Text(
                text = if (state.transcript.isNotBlank()) state.transcript else state.mainText,
                color = textColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = fontFamily,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(cardBgColor)
                    .border(1.dp, primaryColor.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_waveform),
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = hints[hintIdx],
                        color = mutedColor,
                        fontSize = 11.5.sp,
                        fontFamily = fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        is OverlayState.Processing -> {
            if (state.transcript.isNotBlank()) {
                Text(
                    text = "You: ${state.transcript}",
                    color = mutedColor,
                    fontSize = 12.5.sp,
                    fontFamily = fontFamily,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            Text(
                text = state.statusText,
                color = primaryColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = fontFamily
            )
        }

        is OverlayState.Speaking -> {
            if (state.transcript.isNotBlank()) {
                Text(
                    text = "You: ${state.transcript}",
                    color = mutedColor,
                    fontSize = 12.sp,
                    fontFamily = fontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp, max = 112.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardBgColor)
                    .border(1.dp, primaryColor.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(10.dp)
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = state.replyText.ifBlank { "Speaking…" },
                        color = textColor,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        fontFamily = fontFamily
                    )
                }
            }
        }

        is OverlayState.Executing -> {
            Text(
                text = state.actionLabel,
                color = accentColor,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = fontFamily
            )
        }

        is OverlayState.Error -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = state.message,
                    color = Color(0xFFFB7185),
                    fontSize = 13.sp,
                    fontFamily = fontFamily,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.canRetry) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(primaryColor.copy(alpha = 0.2f))
                            .border(1.dp, primaryColor, RoundedCornerShape(999.dp))
                            .clickable { params.callbacks.onRetry() }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Retry",
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = fontFamily
                        )
                    }
                }
            }
        }

        OverlayState.Idle -> {
            Text(
                text = "Tap mic or speak…",
                color = mutedColor,
                fontSize = 13.sp,
                fontFamily = fontFamily
            )
        }
    }
}

@Composable
internal fun OverlayBottomActionBar(
    params: OverlayRenderParams,
    primaryColor: Color,
    secondaryColor: Color,
    iconTint: Color
) {
    val cfg = params.config
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .requiredHeight(56.dp)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (cfg.showKeyboardButton) {
            SmallActionCircle(
                iconRes = R.drawable.ic_chat,
                contentDesc = "Keyboard",
                active = params.isKeyboardMode,
                accentColor = primaryColor,
                iconTint = iconTint,
                onClick = { params.callbacks.onToggleKeyboard(!params.isKeyboardMode) }
            )
        }
        if (cfg.showCancelButton) {
            SmallActionCircle(
                iconRes = R.drawable.ic_close,
                contentDesc = "Cancel",
                active = false,
                accentColor = Color(0xFFFB7185),
                iconTint = iconTint,
                onClick = { params.callbacks.onDismiss("cancel_button") }
            )
        }
        if (cfg.showStopButton) {
            val isPaused = params.isSessionPaused || params.state is OverlayState.Idle
            val ringColors = if (isPaused) {
                listOf(Color(0xFF10B981), Color(0xFF00E5FF))
            } else {
                listOf(primaryColor, secondaryColor)
            }
            Box(
                modifier = Modifier
                    .requiredSize(52.dp)
                    .clip(CircleShape)
                    .background(if (isPaused) Color(0xFF07221B) else Color(0xFF0A1224))
                    .border(2.2.dp, Brush.linearGradient(ringColors), CircleShape)
                    .clickable {
                        if (isPaused) {
                            params.callbacks.onResumeSession()
                        } else {
                            params.callbacks.onStopSession()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isPaused) {
                    // Crisp vector Play triangle to resume session while overlay stays open
                    Canvas(modifier = Modifier.requiredSize(18.dp)) {
                        val path = Path().apply {
                            moveTo(size.width * 0.25f, size.height * 0.14f)
                            lineTo(size.width * 0.88f, size.height * 0.5f)
                            lineTo(size.width * 0.25f, size.height * 0.86f)
                            close()
                        }
                        drawPath(path = path, color = Color(0xFF34D399))
                    }
                } else {
                    // Crisp Stop square (pauses session WITHOUT closing overlay)
                    Box(
                        modifier = Modifier
                            .requiredSize(15.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(iconTint)
                    )
                }
            }
        }
        if (cfg.showSettingsButton) {
            SmallActionCircle(
                iconRes = R.drawable.ic_settings,
                contentDesc = "Settings",
                active = false,
                accentColor = primaryColor,
                iconTint = iconTint,
                onClick = { params.callbacks.onOpenSettings() }
            )
        }
        if (cfg.showVoiceModeButton) {
            SmallActionCircle(
                iconRes = R.drawable.ic_mic,
                contentDesc = "Voice mode",
                active = params.isContinuousVoiceMode,
                accentColor = secondaryColor,
                iconTint = iconTint,
                onClick = { params.callbacks.onToggleVoiceMode() }
            )
        }
    }
}

@Composable
private fun SmallActionCircle(
    iconRes: Int,
    contentDesc: String,
    active: Boolean,
    accentColor: Color,
    iconTint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .requiredSize(44.dp)
            .clip(CircleShape)
            .background(if (active) accentColor.copy(alpha = 0.24f) else Color(0x1EFFFFFF))
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) accentColor else Color(0x3DFFFFFF),
                shape = CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDesc,
            tint = if (active) accentColor else iconTint,
            modifier = Modifier.requiredSize(20.dp)
        )
    }
}
