package com.venomai.free.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.data.model.VenomUiThemeSpec

val LocalVenomDarkMode = staticCompositionLocalOf { false }
val LocalVenomUiThemeSpec = staticCompositionLocalOf<VenomUiThemeSpec> { UiDesignTheme.DEFAULT.spec }

object VenomColors {
    var isDarkMode by mutableStateOf(false)
        internal set

    var activeDesignTheme by mutableStateOf(UiDesignTheme.DEFAULT)
        internal set

    private val isCustomTheme: Boolean
        get() = activeDesignTheme != UiDesignTheme.DEFAULT

    private val spec: VenomUiThemeSpec
        get() = activeDesignTheme.spec

    val DeepSpace: Color get() = when {
        isCustomTheme -> spec.bgTop
        isDarkMode -> Color(0xFF0B1020)
        else -> Color(0xFFEEF1FB)
    }
    val MidnightSurface: Color get() = when {
        isCustomTheme -> spec.surface
        isDarkMode -> Color(0xFF141C30)
        else -> Color(0xFFF8FAFF)
    }
    val GlassFill: Color get() = when {
        isCustomTheme -> spec.surface
        isDarkMode -> Color(0xFF18223A)
        else -> Color(0xFFF8FAFF)
    }
    val GlassFillStrong: Color get() = when {
        isCustomTheme -> spec.surfaceSoft
        isDarkMode -> Color(0xFF1E2A45)
        else -> Color(0xFFEEF3FD)
    }
    val GlassBorder: Color get() = when {
        isCustomTheme -> spec.borderColor
        isDarkMode -> Color(0x667B93FF)
        else -> Color(0x665B7CFA)
    }
    val GlassBorderSubtle: Color get() = when {
        isCustomTheme -> spec.borderColor.copy(alpha = 0.45f)
        isDarkMode -> Color(0x443B4D75)
        else -> Color(0x336B7CA8)
    }

    val CyanAccent: Color get() = when {
        isCustomTheme -> spec.accentSecondary
        isDarkMode -> Color(0xFF38BDF8)
        else -> Color(0xFF0EA5E9)
    }
    val VioletAccent: Color get() = when {
        isCustomTheme -> spec.accentPrimary
        isDarkMode -> Color(0xFF7B93FF)
        else -> Color(0xFF5B7CFA)
    }
    val EmeraldAccent: Color get() = if (isDarkMode) Color(0xFF34D399) else Color(0xFF10B981)
    val AmberAccent: Color get() = if (isDarkMode) Color(0xFFFBBF24) else Color(0xFFD97706)
    val CrimsonAccent: Color get() = if (isDarkMode) Color(0xFFFB7185) else Color(0xFFE11D48)

    val TextPrimary: Color get() = when {
        isCustomTheme -> spec.textPrimary
        isDarkMode -> Color(0xFFF1F5FF)
        else -> Color(0xFF2B3350)
    }
    val TextSecondary: Color get() = when {
        isCustomTheme -> spec.textSecondary
        isDarkMode -> Color(0xFFA7B7DA)
        else -> Color(0xFF5D6A8A)
    }
    val TextMuted: Color get() = when {
        isCustomTheme -> spec.textSecondary.copy(alpha = 0.82f)
        isDarkMode -> Color(0xFF8C9EC4)
        else -> Color(0xFF7B87A6)
    }

    /**
     * WCAG luminance-aware foreground ink color for any filled accent button/chip.
     * Guarantees crisp text readability on every UI Design Theme (Gold, Cyan, Emerald, Violet, Clay).
     */
    fun onAccent(bg: Color = VioletAccent): Color {
        val luminance = 0.2126f * bg.red + 0.7152f * bg.green + 0.0722f * bg.blue
        return if (luminance > 0.50f) Color(0xFF0A0F1E) else Color.White
    }
}

object VenomDimens {
    val ScreenHorizontalPadding = 18.dp
    val CardCornerRadius = 28.dp
    val PillCornerRadius = 28.dp
    val SmallButtonSize = 46.dp
    val CenterActionButtonSize = 66.dp
}

private val VenomClayColorScheme = lightColorScheme(
    primary = Color(0xFF5B7CFA),
    onPrimary = Color.White,
    secondary = Color(0xFF0EA5E9),
    onSecondary = Color.White,
    tertiary = Color(0xFF10B981),
    background = Color(0xFFEEF1FB),
    onBackground = Color(0xFF2B3350),
    surface = Color(0xFFF8FAFF),
    onSurface = Color(0xFF2B3350),
    surfaceVariant = Color(0xFFE6ECFA),
    onSurfaceVariant = Color(0xFF5D6A8A),
    error = Color(0xFFE11D48),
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

private val VenomDarkColorScheme = darkColorScheme(
    primary = Color(0xFF7B93FF),
    onPrimary = Color(0xFF0A0F1E),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF0A0F1E),
    tertiary = Color(0xFF34D399),
    background = Color(0xFF0B1020),
    onBackground = Color(0xFFF1F5FF),
    surface = Color(0xFF141C30),
    onSurface = Color(0xFFF1F5FF),
    surfaceVariant = Color(0xFF1D2742),
    onSurfaceVariant = Color(0xFFA7B7DA),
    error = Color(0xFFFB7185),
    onError = Color(0xFF0A0F1E)
)

@Composable
fun VenomAiTheme(
    darkMode: Boolean = false,
    designTheme: UiDesignTheme = UiDesignTheme.DEFAULT,
    content: @Composable () -> Unit
) {
    val effectiveDark = if (designTheme != UiDesignTheme.DEFAULT) designTheme.spec.isDark else darkMode
    VenomColors.activeDesignTheme = designTheme
    VenomColors.isDarkMode = effectiveDark

    val colorScheme = when {
        designTheme != UiDesignTheme.DEFAULT && designTheme.spec.isDark -> darkColorScheme(
            primary = designTheme.spec.accentPrimary,
            onPrimary = VenomColors.onAccent(designTheme.spec.accentPrimary),
            secondary = designTheme.spec.accentSecondary,
            onSecondary = VenomColors.onAccent(designTheme.spec.accentSecondary),
            tertiary = Color(0xFF34D399),
            background = designTheme.spec.bgTop,
            onBackground = designTheme.spec.textPrimary,
            surface = designTheme.spec.surface,
            onSurface = designTheme.spec.textPrimary,
            surfaceVariant = designTheme.spec.surfaceSoft,
            onSurfaceVariant = designTheme.spec.textSecondary,
            error = Color(0xFFFB7185),
            onError = Color(0xFF0A0F1E)
        )
        designTheme != UiDesignTheme.DEFAULT -> lightColorScheme(
            primary = designTheme.spec.accentPrimary,
            onPrimary = VenomColors.onAccent(designTheme.spec.accentPrimary),
            secondary = designTheme.spec.accentSecondary,
            onSecondary = VenomColors.onAccent(designTheme.spec.accentSecondary),
            tertiary = Color(0xFF10B981),
            background = designTheme.spec.bgTop,
            onBackground = designTheme.spec.textPrimary,
            surface = designTheme.spec.surface,
            onSurface = designTheme.spec.textPrimary,
            surfaceVariant = designTheme.spec.surfaceSoft,
            onSurfaceVariant = designTheme.spec.textSecondary,
            error = Color(0xFFE11D48),
            onError = Color.White
        )
        effectiveDark -> VenomDarkColorScheme
        else -> VenomClayColorScheme
    }

    CompositionLocalProvider(
        LocalVenomDarkMode provides effectiveDark,
        LocalVenomUiThemeSpec provides designTheme.spec
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VenomTypography,
            content = content
        )
    }
}

@Immutable
data class BuildStudioPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val primary: Color,
    val secondary: Color,
    val success: Color,
    val warning: Color,
    val danger: Color
)

private val BuildStudioLightPalette = BuildStudioPalette(
    isDark = false,
    bgTop = Color(0xFFF3F6FF),
    bgBottom = Color(0xFFE7EEFC),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF8FAFF),
    surfaceSubtle = Color(0xFFEDF2FC),
    border = Color(0xFFD0DCF5),
    textPrimary = Color(0xFF172038),
    textSecondary = Color(0xFF4C5A7A),
    primary = Color(0xFF4763E4),
    secondary = Color(0xFF0284C7),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    danger = Color(0xFFDC2626)
)

private val BuildStudioDarkPalette = BuildStudioPalette(
    isDark = true,
    bgTop = Color(0xFF0A0F1E),
    bgBottom = Color(0xFF11192E),
    surface = Color(0xFF161F36),
    surfaceElevated = Color(0xFF1D2844),
    surfaceSubtle = Color(0xFF121A2E),
    border = Color(0xFF2B3B63),
    textPrimary = Color(0xFFF1F5FF),
    textSecondary = Color(0xFF9FB0D6),
    primary = Color(0xFF7B93FF),
    secondary = Color(0xFF38BDF8),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFB7185)
)

private val BuildStudioLightColorScheme = lightColorScheme(
    primary = BuildStudioLightPalette.primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE5FF),
    onPrimaryContainer = Color(0xFF15235E),
    secondary = BuildStudioLightPalette.secondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6F0FF),
    onSecondaryContainer = Color(0xFF063754),
    tertiary = BuildStudioLightPalette.success,
    background = BuildStudioLightPalette.bgTop,
    onBackground = BuildStudioLightPalette.textPrimary,
    surface = BuildStudioLightPalette.surface,
    onSurface = BuildStudioLightPalette.textPrimary,
    surfaceVariant = BuildStudioLightPalette.surfaceSubtle,
    onSurfaceVariant = BuildStudioLightPalette.textSecondary,
    outline = BuildStudioLightPalette.border,
    error = BuildStudioLightPalette.danger,
    onError = Color.White
)

private val BuildStudioDarkColorScheme = darkColorScheme(
    primary = BuildStudioDarkPalette.primary,
    onPrimary = Color(0xFF091336),
    primaryContainer = Color(0xFF283A75),
    onPrimaryContainer = Color(0xFFE3E9FF),
    secondary = BuildStudioDarkPalette.secondary,
    onSecondary = Color(0xFF06253A),
    secondaryContainer = Color(0xFF0E3F5E),
    onSecondaryContainer = Color(0xFFD2F1FF),
    tertiary = BuildStudioDarkPalette.success,
    background = BuildStudioDarkPalette.bgTop,
    onBackground = BuildStudioDarkPalette.textPrimary,
    surface = BuildStudioDarkPalette.surface,
    onSurface = BuildStudioDarkPalette.textPrimary,
    surfaceVariant = BuildStudioDarkPalette.surfaceSubtle,
    onSurfaceVariant = BuildStudioDarkPalette.textSecondary,
    outline = BuildStudioDarkPalette.border,
    error = BuildStudioDarkPalette.danger,
    onError = Color(0xFF360612)
)

val LocalBuildStudioPalette = staticCompositionLocalOf { BuildStudioLightPalette }

@Composable
fun VenomBuildStudioTheme(
    themeMode: BuildStudioThemeMode,
    systemInDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Always honor the active Venom AI UI Design Theme (VenomColors) so Build Studio matches the whole app seamlessly!
    val hasCustomAppDesign = VenomColors.activeDesignTheme != UiDesignTheme.DEFAULT
    val useDark = if (hasCustomAppDesign) {
        VenomColors.activeDesignTheme.spec.isDark
    } else {
        when (themeMode) {
            BuildStudioThemeMode.DARK -> true
            BuildStudioThemeMode.LIGHT -> false
            BuildStudioThemeMode.SYSTEM -> VenomColors.isDarkMode || systemInDarkTheme
        }
    }

    val palette = if (hasCustomAppDesign) {
        val spec = VenomColors.activeDesignTheme.spec
        BuildStudioPalette(
            isDark = spec.isDark,
            bgTop = spec.bgTop,
            bgBottom = spec.bgBottom,
            surface = spec.surface,
            surfaceElevated = spec.surfaceSoft,
            surfaceSubtle = spec.bgBottom,
            border = spec.borderColor,
            textPrimary = spec.textPrimary,
            textSecondary = spec.textSecondary,
            primary = spec.accentPrimary,
            secondary = spec.accentSecondary,
            success = if (spec.isDark) Color(0xFF34D399) else Color(0xFF059669),
            warning = if (spec.isDark) Color(0xFFFBBF24) else Color(0xFFD97706),
            danger = if (spec.isDark) Color(0xFFFB7185) else Color(0xFFDC2626)
        )
    } else if (useDark) {
        BuildStudioDarkPalette
    } else {
        BuildStudioLightPalette
    }

    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = VenomColors.onAccent(palette.primary),
            secondary = palette.secondary,
            onSecondary = VenomColors.onAccent(palette.secondary),
            tertiary = palette.success,
            background = palette.bgTop,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.danger,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = VenomColors.onAccent(palette.primary),
            secondary = palette.secondary,
            onSecondary = VenomColors.onAccent(palette.secondary),
            tertiary = palette.success,
            background = palette.bgTop,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.danger,
            onError = Color.White
        )
    }

    CompositionLocalProvider(LocalBuildStudioPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VenomTypography,
            content = content
        )
    }
}
