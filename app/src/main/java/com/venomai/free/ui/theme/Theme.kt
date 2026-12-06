package com.venomai.free.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object VenomColors {
    val DeepSpace = Color(0xFFEEF1FB)
    val MidnightSurface = Color(0xFFF8FAFF)
    val GlassFill = Color(0xFFF8FAFF)
    val GlassFillStrong = Color(0xFFEEF3FD)
    val GlassBorder = Color(0x665B7CFA)
    val GlassBorderSubtle = Color(0x336B7CA8)

    val CyanAccent = Color(0xFF0EA5E9)
    val VioletAccent = Color(0xFF5B7CFA)
    val EmeraldAccent = Color(0xFF10B981)
    val AmberAccent = Color(0xFFD97706)
    val CrimsonAccent = Color(0xFFE11D48)

    val TextPrimary = Color(0xFF2B3350)
    val TextSecondary = Color(0xFF5D6A8A)
    val TextMuted = Color(0xFF7B87A6)
}

object VenomDimens {
    val ScreenHorizontalPadding = 18.dp
    val CardCornerRadius = 28.dp
    val PillCornerRadius = 28.dp
    val SmallButtonSize = 46.dp
    val CenterActionButtonSize = 66.dp
}

private val VenomClayColorScheme = lightColorScheme(
    primary = VenomColors.VioletAccent,
    onPrimary = Color.White,
    secondary = VenomColors.CyanAccent,
    onSecondary = Color.White,
    tertiary = VenomColors.EmeraldAccent,
    background = VenomColors.DeepSpace,
    onBackground = VenomColors.TextPrimary,
    surface = VenomColors.MidnightSurface,
    onSurface = VenomColors.TextPrimary,
    surfaceVariant = Color(0xFFE6ECFA),
    onSurfaceVariant = VenomColors.TextSecondary,
    error = VenomColors.CrimsonAccent,
    onError = Color.White
)

private val VenomTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = 1.sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        letterSpacing = 0.8.sp
    )
)

@Composable
fun VenomAiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VenomClayColorScheme,
        typography = VenomTypography,
        content = content
    )
}
