package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "aurora")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "auroraDrift"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VenomColors.DeepSpace)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            val cyanCenter = Offset(
                x = w * (0.22f + 0.08f * cos(drift)),
                y = h * (0.18f + 0.06f * sin(drift))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x3600E5FF), Color.Transparent),
                    center = cyanCenter,
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = cyanCenter
            )

            val violetCenter = Offset(
                x = w * (0.82f + 0.07f * sin(drift)),
                y = h * (0.76f + 0.05f * cos(drift))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x388B5CF6), Color.Transparent),
                    center = violetCenter,
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = violetCenter
            )
        }
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    borderAccent: Color = VenomColors.GlassBorder,
    fillColor: Color = VenomColors.GlassFill,
    padding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            borderAccent,
            VenomColors.GlassBorderSubtle,
            Color(0x288B5CF6)
        )
    )
    val baseModifier = modifier
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    fillColor,
                    Color(0x120B1020)
                )
            )
        )
        .border(width = 1.dp, brush = borderBrush, shape = shape)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }

    Column(
        modifier = baseModifier.padding(padding),
        content = content
    )
}

@Composable
fun GlassIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = VenomColors.TextPrimary,
    size: Dp = 46.dp,
    accentBorder: Color = VenomColors.GlassBorder
) {
    val shape = RoundedCornerShape(15.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0x28FFFFFF), Color(0x140B1020))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(accentBorder, Color(0x1AFFFFFF))),
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun ConnectionStatusPill(
    connectionState: LiveConnectionState,
    hasApiKey: Boolean,
    modifier: Modifier = Modifier
) {
    val (label, dotColor) = when {
        !hasApiKey -> "KEY REQUIRED" to VenomColors.AmberAccent
        connectionState == LiveConnectionState.CONNECTING -> "CONNECTING" to VenomColors.AmberAccent
        connectionState == LiveConnectionState.LISTENING -> "LIVE LISTENING" to VenomColors.EmeraldAccent
        connectionState == LiveConnectionState.SPEAKING -> "VENOM SPEAKING" to VenomColors.VioletAccent
        connectionState == LiveConnectionState.ERROR -> "OFFLINE" to VenomColors.CrimsonAccent
        else -> "STANDBY" to VenomColors.CyanAccent
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color(0x22FFFFFF))
            .border(1.dp, dotColor.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun ErrorGlassBanner(
    message: String,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        borderAccent = VenomColors.CrimsonAccent.copy(alpha = 0.7f),
        fillColor = Color(0x29F43F5E),
        padding = 12.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_error),
                contentDescription = "Error",
                tint = VenomColors.CrimsonAccent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_close),
                contentDescription = "Dismiss error",
                tint = VenomColors.TextSecondary,
                modifier = Modifier
                    .size(20.dp)
                    .clickable(onClick = onDismiss)
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onAction,
                border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(text = actionLabel, color = VenomColors.TextPrimary)
            }
        }
    }
}

@Composable
fun EmptyStateGlassCard(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        padding = 24.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                    .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = title,
                    tint = VenomColors.CyanAccent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color(0xFF041318)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(text = actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun GlassConfirmationDialog(
    @DrawableRes iconRes: Int,
    title: String,
    message: String,
    confirmText: String,
    dismissText: String = "Cancel",
    accentColor: Color = VenomColors.CyanAccent,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(
            shape = RoundedCornerShape(26.dp),
            borderAccent = accentColor.copy(alpha = 0.65f),
            fillColor = Color(0xE80D1426),
            padding = 22.dp
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(text = dismissText, color = VenomColors.TextSecondary)
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = if (accentColor == VenomColors.CrimsonAccent) Color.White else Color(0xFF041318)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(text = confirmText, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
