package com.venomai.free.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object VenomColors {
    val DeepSpace = Color(0xFF05080F)
    val MidnightSurface = Color(0xFF0C1222)
    val GlassFill = Color(0x18FFFFFF)
    val GlassFillStrong = Color(0x24FFFFFF)
    val GlassBorder = Color(0x4035E0FF)
    val GlassBorderSubtle = Color(0x22FFFFFF)

    val CyanAccent = Color(0xFF35E0FF)
    val VioletAccent = Color(0xFF5B8CFF)
    val EmeraldAccent = Color(0xFF10B981)
    val AmberAccent = Color(0xFFF59E0B)
    val CrimsonAccent = Color(0xFFF43F5E)

    val TextPrimary = Color(0xFFF3F7FF)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

object VenomDimens {
    val ScreenHorizontalPadding = 18.dp
    val CardCornerRadius = 20.dp
    val PillCornerRadius = 24.dp
    val SmallButtonSize = 46.dp
    val CenterActionButtonSize = 68.dp
}

private val VenomDarkColorScheme = darkColorScheme(
    primary = VenomColors.CyanAccent,
    onPrimary = Color(0xFF031419),
    secondary = VenomColors.VioletAccent,
    onSecondary = Color(0xFFFFFFFF),
    tertiary = VenomColors.EmeraldAccent,
    background = VenomColors.DeepSpace,
    onBackground = VenomColors.TextPrimary,
    surface = VenomColors.MidnightSurface,
    onSurface = VenomColors.TextPrimary,
    surfaceVariant = Color(0xFF111A2E),
    onSurfaceVariant = VenomColors.TextSecondary,
    error = VenomColors.CrimsonAccent,
    onError = Color(0xFFFFFFFF)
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
        colorScheme = VenomDarkColorScheme,
        typography = VenomTypography,
        content = content
    )
}
