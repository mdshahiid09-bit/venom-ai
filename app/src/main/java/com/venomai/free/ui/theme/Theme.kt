package com.venomai.free.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VenomColors {
    val DeepSpace = Color(0xFF05070E)
    val MidnightSurface = Color(0xFF0B1020)
    val GlassFill = Color(0x1CFFFFFF)
    val GlassFillStrong = Color(0x28FFFFFF)
    val GlassBorder = Color(0x387BE8FF)
    val GlassBorderSubtle = Color(0x24FFFFFF)

    val CyanAccent = Color(0xFF00E5FF)
    val VioletAccent = Color(0xFF8B5CF6)
    val EmeraldAccent = Color(0xFF10B981)
    val AmberAccent = Color(0xFFF59E0B)
    val CrimsonAccent = Color(0xFFF43F5E)

    val TextPrimary = Color(0xFFF3F7FF)
    val TextSecondary = Color(0xFF9FB0CC)
    val TextMuted = Color(0xFF6B7C99)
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
    surfaceVariant = Color(0xFF131B30),
    onSurfaceVariant = VenomColors.TextSecondary,
    error = VenomColors.CrimsonAccent,
    onError = Color(0xFFFFFFFF)
)

private val VenomTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp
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
