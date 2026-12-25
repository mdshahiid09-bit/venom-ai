package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import androidx.compose.ui.draw.clip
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

@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    ClayPastelBackground(modifier = modifier, content = content)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    borderAccent: Color = VenomColors.GlassBorder,
    fillColor: Color = ClayColors.SurfaceWhite,
    padding: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val activeTheme = VenomColors.activeDesignTheme
    val spec = activeTheme.spec
    val isCustom = activeTheme != com.venomai.free.data.model.UiDesignTheme.DEFAULT
    val cardColor = when {
        isCustom -> (if (fillColor.alpha < 0.85f) spec.surface else fillColor).copy(alpha = spec.cardSurfaceAlpha)
        fillColor.alpha < 0.85f -> ClayColors.SurfaceWhite
        else -> fillColor
    }
    val cornerDp = if (isCustom) spec.cornerRadiusDp.dp else 28.dp
    val depthDp = if (isCustom) spec.elevationDp.dp else 8.dp
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Column(
        modifier = modifier
            .then(
                if (isCustom && spec.elevationDp <= 2.5f) {
                    Modifier
                        .clip(RoundedCornerShape(cornerDp))
                        .background(cardColor)
                        .border(spec.borderWidthDp.dp, borderAccent, RoundedCornerShape(cornerDp))
                } else {
                    Modifier
                        .claySurface(
                            color = cardColor,
                            cornerRadius = cornerDp,
                            depth = depthDp.coerceAtLeast(1.dp),
                            isPressed = onClick != null && pressed
                        )
                        .then(
                            if (isCustom) Modifier.border(spec.borderWidthDp.dp, borderAccent.copy(alpha = 0.7f), RoundedCornerShape(cornerDp))
                            else Modifier
                        )
                }
            )
            .let {
                if (onClick != null) {
                    it.clickable(interactionSource = interaction, indication = null) {
                        VenomHaptics.perform(view, HapticStyle.CLICK)
                        onClick()
                    }
                } else {
                    it
                }
            }
            .padding(padding),
        content = content
    )
}

@Composable
fun GlassIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = ClayColors.TextDark,
    size: Dp = 46.dp,
    accentBorder: Color = VenomColors.GlassBorder
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .size(size)
            .claySurface(
                color = ClayColors.SurfaceWhite,
                cornerRadius = 28.dp,
                depth = 7.dp,
                isPressed = pressed
            )
            .clickable(interactionSource = interaction, indication = null) {
                VenomHaptics.perform(view, HapticStyle.CLICK)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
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
        connectionState == LiveConnectionState.CONNECTING -> "CONNECTING" to VenomColors.VioletAccent
        connectionState == LiveConnectionState.RECONNECTING -> "RECONNECTING" to VenomColors.AmberAccent
        connectionState == LiveConnectionState.INTERRUPTED -> "INTERRUPTED" to VenomColors.CyanAccent
        connectionState == LiveConnectionState.LISTENING -> "LIVE LISTENING" to VenomColors.EmeraldAccent
        connectionState == LiveConnectionState.THINKING -> "THINKING" to VenomColors.VioletAccent
        connectionState == LiveConnectionState.SPEAKING -> "SPEAKING" to Color(0xFFEC4899)
        connectionState == LiveConnectionState.ERROR -> "OFFLINE" to VenomColors.CrimsonAccent
        else -> "STANDBY" to VenomColors.CyanAccent
    }

    Row(
        modifier = modifier
            .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 6.dp)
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
            color = ClayColors.TextDark,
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .claySurface(color = ClayColors.ChipErrorPink, cornerRadius = 28.dp, depth = 7.dp)
            .padding(14.dp)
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
                color = ClayColors.TextDark,
                modifier = Modifier.weight(1f)
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_close),
                contentDescription = "Dismiss error",
                tint = ClayColors.TextMuted,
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
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(text = actionLabel, color = ClayColors.TextDark)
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
                    .size(58.dp)
                    .claySurface(color = ClayColors.UserBubbleSky, cornerRadius = 29.dp, depth = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = title,
                    tint = ClayColors.AccentBlue,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = ClayColors.TextDark,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = ClayColors.TextMuted,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClayColors.AccentBlue,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(20.dp)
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
    accentColor: Color = ClayColors.AccentBlue,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 30.dp, depth = 12.dp)
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .claySurface(color = accentColor.copy(alpha = 0.16f), cornerRadius = 22.dp, depth = 5.dp),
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
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = ClayColors.TextMuted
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
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(text = dismissText, color = ClayColors.TextMuted, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(text = confirmText, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
