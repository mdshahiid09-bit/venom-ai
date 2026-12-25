package com.venomai.free.ui.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.ui.theme.ThemeContrastAudit

enum class SurfaceStyle {
    CLAY_3D,
    GLASS_FROSTED,
    HUD_CHAMFERED,
    BRUTALIST_FLAT,
    DEFAULT
}

enum class NavBarStyle {
    FLOATING_PILL,
    FULL_WIDTH_FLAT,
    CHAMFERED_HUD,
    ELEVATED_CLAY_DOCK
}

enum class HeaderStyle {
    FLOATING_CIRCLES,
    FLAT_BORDERLESS,
    TACTICAL_BORDERED_STRIP,
    CLAY_SOFT_RAISED
}

enum class DividerStyle {
    HAIRLINE,
    DOUBLE_DASHED_HUD,
    HEAVY_SOLID_BRUTAL,
    NONE_SOFT_GAP
}

enum class OrbStyle {
    SOFT_CLAY,
    LIQUID_GLASS,
    TACTICAL_HUD_RING,
    BOLD_POP_FLAT
}

enum class VenomTextTransform {
    NONE,
    UPPERCASE
}

enum class VenomFontToken {
    ROUNDED,
    SANS,
    MONOSPACE,
    SERIF
}

@Immutable
data class VenomSemanticColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val outline: Color,
    val outlineStrong: Color,
    val icon: Color,
    val iconMuted: Color,
    val danger: Color,
    val success: Color
)

@Immutable
data class CardStyle(
    val cornerRadius: Dp,
    val cutCornerSize: Dp = 0.dp,
    val borderWidth: Dp = 1.dp,
    val elevation: Dp = 0.dp,
    val hardOffsetShadowDp: Dp = 0.dp,
    val surfaceStyle: SurfaceStyle = SurfaceStyle.DEFAULT,
    val surfaceAlpha: Float = 1.0f
)

@Immutable
data class ButtonStyle(
    val cornerRadius: Dp,
    val cutCornerSize: Dp = 0.dp,
    val borderWidth: Dp = 0.dp,
    val elevation: Dp = 0.dp,
    val hardOffsetShadowDp: Dp = 0.dp,
    val textTransform: VenomTextTransform = VenomTextTransform.NONE,
    val horizontalPadding: Dp = 18.dp,
    val verticalPadding: Dp = 12.dp,
    val isPill: Boolean = false,
    val useGlow: Boolean = false
)

@Immutable
data class VenomTypographyTokens(
    val fontToken: VenomFontToken,
    val titleWeight: Int,
    val letterSpacingSp: Float = 0f
) {
    val fontFamily: FontFamily
        get() = when (fontToken) {
            VenomFontToken.MONOSPACE -> FontFamily.Monospace
            VenomFontToken.SERIF -> FontFamily.Serif
            VenomFontToken.ROUNDED -> FontFamily.SansSerif
            VenomFontToken.SANS -> FontFamily.SansSerif
        }

    val composeTitleWeight: FontWeight
        get() = FontWeight(titleWeight.coerceIn(400, 900))
}

@Immutable
data class VenomSpacingTokens(
    val cardPadding: Dp,
    val sectionSpacing: Dp
)

/**
 * Full-App strongly-typed Design System combining semantic colors, real geometry,
 * button physics, header chrome, bottom dock layout, typography, spacing, dividers & orb finish.
 */
@Immutable
data class VenomDesignSystem(
    val themeId: String,
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val isHeroTheme: Boolean,
    val colors: VenomSemanticColors,
    val cardStyle: CardStyle,
    val buttonStyle: ButtonStyle,
    val navBarStyle: NavBarStyle,
    val headerStyle: HeaderStyle,
    val dividerStyle: DividerStyle,
    val orbStyle: OrbStyle,
    val typography: VenomTypographyTokens,
    val spacing: VenomSpacingTokens
)

val LocalVenomDesignSystem = staticCompositionLocalOf<VenomDesignSystem> {
    VenomDesignSystems.defaultClay
}

object VenomDesignSystems {

    private fun buildVerifiedColors(
        isDark: Boolean,
        background: Color,
        surface: Color,
        surfaceElevated: Color,
        surfaceVariant: Color,
        primary: Color,
        secondary: Color,
        onBackgroundPref: Color,
        onSurfacePref: Color,
        onSurfaceMutedPref: Color,
        outline: Color,
        outlineStrongPref: Color,
        danger: Color = if (isDark) Color(0xFFFB7185) else Color(0xFFBE123C),
        success: Color = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
    ): VenomSemanticColors {
        val safeOnBg = ThemeContrastAudit.ensureReadableForeground(onBackgroundPref, background, 4.5)
        val safeOnSurface = ThemeContrastAudit.ensureReadableForeground(onSurfacePref, surface, 4.5)
        val safeOnSurfaceElev = ThemeContrastAudit.ensureReadableForeground(safeOnSurface, surfaceElevated, 4.5)
        val finalOnSurface = if (ThemeContrastAudit.contrastRatio(safeOnSurfaceElev, surface) >= 4.5) {
            safeOnSurfaceElev
        } else {
            ThemeContrastAudit.bestOnColor(surface)
        }
        val safeMuted = ThemeContrastAudit.ensureReadableForeground(onSurfaceMutedPref, surface, 3.0)
        val safeOnPrimary = ThemeContrastAudit.bestOnColor(primary)
        val safeOnSecondary = ThemeContrastAudit.bestOnColor(secondary)
        val safeOutlineStrong = if (ThemeContrastAudit.contrastRatio(outlineStrongPref, surface) >= 3.0) {
            outlineStrongPref
        } else {
            if (isDark) Color(0xFF8B99B5) else Color(0xFF475569)
        }
        return VenomSemanticColors(
            background = background,
            surface = surface,
            surfaceElevated = surfaceElevated,
            surfaceVariant = surfaceVariant,
            onBackground = safeOnBg,
            onSurface = finalOnSurface,
            onSurfaceMuted = safeMuted,
            primary = primary,
            onPrimary = safeOnPrimary,
            secondary = secondary,
            onSecondary = safeOnSecondary,
            outline = outline,
            outlineStrong = safeOutlineStrong,
            icon = finalOnSurface,
            iconMuted = safeMuted,
            danger = danger,
            success = success
        )
    }

    /**
     * Default Clay (Free plan baseline matching Venom Ai's soft pastel signature look).
     */
    val defaultClay: VenomDesignSystem = VenomDesignSystem(
        themeId = UiDesignTheme.DEFAULT_CLAY.id,
        displayName = UiDesignTheme.DEFAULT_CLAY.displayName,
        subtitle = UiDesignTheme.DEFAULT_CLAY.subtitle,
        isDark = false,
        isHeroTheme = false,
        colors = buildVerifiedColors(
            isDark = false,
            background = Color(0xFFEEF1FB),
            surface = Color(0xFFF8FAFF),
            surfaceElevated = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE5ECFA),
            primary = Color(0xFF4162E8),
            secondary = Color(0xFF0284C7),
            onBackgroundPref = Color(0xFF1F2740),
            onSurfacePref = Color(0xFF1F2740),
            onSurfaceMutedPref = Color(0xFF53607E),
            outline = Color(0x336B7CA8),
            outlineStrongPref = Color(0xFF64748B)
        ),
        cardStyle = CardStyle(
            cornerRadius = 26.dp,
            borderWidth = 1.dp,
            elevation = 8.dp,
            surfaceStyle = SurfaceStyle.CLAY_3D
        ),
        buttonStyle = ButtonStyle(
            cornerRadius = 26.dp,
            borderWidth = 0.dp,
            elevation = 5.dp,
            isPill = true
        ),
        navBarStyle = NavBarStyle.ELEVATED_CLAY_DOCK,
        headerStyle = HeaderStyle.FLOATING_CIRCLES,
        dividerStyle = DividerStyle.HAIRLINE,
        orbStyle = OrbStyle.SOFT_CLAY,
        typography = VenomTypographyTokens(VenomFontToken.ROUNDED, titleWeight = 700, letterSpacingSp = 0f),
        spacing = VenomSpacingTokens(cardPadding = 18.dp, sectionSpacing = 14.dp)
    )

    /**
     * HERO 1: 3D Claymorphism Pro (Light)
     * Sculpted soft-pearl raised cards (30dp radius, dual highlight/shadow), pill puffy buttons,
     * elevated clay dock, soft raised header, spacious padding, SOFT_CLAY orb.
     */
    val claymorphismPro: VenomDesignSystem = VenomDesignSystem(
        themeId = UiDesignTheme.CLAYMORPHISM_PRO.id,
        displayName = UiDesignTheme.CLAYMORPHISM_PRO.displayName,
        subtitle = UiDesignTheme.CLAYMORPHISM_PRO.subtitle,
        isDark = false,
        isHeroTheme = true,
        colors = buildVerifiedColors(
            isDark = false,
            background = Color(0xFFE7EEFA),
            surface = Color(0xFFFDFEFF),
            surfaceElevated = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE3ECFC),
            primary = Color(0xFF2F52D9),
            secondary = Color(0xFF0A8761),
            onBackgroundPref = Color(0xFF172036),
            onSurfacePref = Color(0xFF172036),
            onSurfaceMutedPref = Color(0xFF475575),
            outline = Color(0x2E3B5BDB),
            outlineStrongPref = Color(0xFF4F6491)
        ),
        cardStyle = CardStyle(
            cornerRadius = 30.dp,
            cutCornerSize = 0.dp,
            borderWidth = 0.75.dp,
            elevation = 12.dp,
            hardOffsetShadowDp = 0.dp,
            surfaceStyle = SurfaceStyle.CLAY_3D,
            surfaceAlpha = 1.0f
        ),
        buttonStyle = ButtonStyle(
            cornerRadius = 32.dp,
            borderWidth = 0.dp,
            elevation = 7.dp,
            horizontalPadding = 22.dp,
            verticalPadding = 14.dp,
            isPill = true,
            useGlow = false
        ),
        navBarStyle = NavBarStyle.ELEVATED_CLAY_DOCK,
        headerStyle = HeaderStyle.CLAY_SOFT_RAISED,
        dividerStyle = DividerStyle.NONE_SOFT_GAP,
        orbStyle = OrbStyle.SOFT_CLAY,
        typography = VenomTypographyTokens(VenomFontToken.ROUNDED, titleWeight = 700, letterSpacingSp = 0.1f),
        spacing = VenomSpacingTokens(cardPadding = 20.dp, sectionSpacing = 18.dp)
    )

    /**
     * HERO 2: Liquid Glassmorphism (Dark)
     * Calm neutral translucent frosted glass panels (24dp radius, 1dp subtle hairline border
     * matching Venom's dotted voice pill card), floating pill nav, floating circles header,
     * airy spacing, LIQUID_GLASS orb.
     */
    val liquidGlass: VenomDesignSystem = VenomDesignSystem(
        themeId = UiDesignTheme.LIQUID_GLASS.id,
        displayName = UiDesignTheme.LIQUID_GLASS.displayName,
        subtitle = UiDesignTheme.LIQUID_GLASS.subtitle,
        isDark = true,
        isHeroTheme = true,
        colors = buildVerifiedColors(
            isDark = true,
            background = Color(0xFF0C1018),
            surface = Color(0xFF151B26),
            surfaceElevated = Color(0xFF1C2432),
            surfaceVariant = Color(0xFF202A3A),
            primary = Color(0xFF38BDF8),
            secondary = Color(0xFFA5B4FC),
            onBackgroundPref = Color(0xFFF3F6FB),
            onSurfacePref = Color(0xFFF3F6FB),
            onSurfaceMutedPref = Color(0xFFA6B2C7),
            outline = Color(0x26FFFFFF),
            outlineStrongPref = Color(0xFF7D8DA6)
        ),
        cardStyle = CardStyle(
            cornerRadius = 24.dp,
            cutCornerSize = 0.dp,
            borderWidth = 1.dp,
            elevation = 3.dp,
            hardOffsetShadowDp = 0.dp,
            surfaceStyle = SurfaceStyle.GLASS_FROSTED,
            surfaceAlpha = 0.80f
        ),
        buttonStyle = ButtonStyle(
            cornerRadius = 24.dp,
            borderWidth = 1.dp,
            elevation = 0.dp,
            horizontalPadding = 20.dp,
            verticalPadding = 12.dp,
            isPill = true,
            useGlow = false
        ),
        navBarStyle = NavBarStyle.FLOATING_PILL,
        headerStyle = HeaderStyle.FLOATING_CIRCLES,
        dividerStyle = DividerStyle.HAIRLINE,
        orbStyle = OrbStyle.LIQUID_GLASS,
        typography = VenomTypographyTokens(VenomFontToken.SANS, titleWeight = 600, letterSpacingSp = 0.15f),
        spacing = VenomSpacingTokens(cardPadding = 18.dp, sectionSpacing = 14.dp)
    )

    /**
     * HERO 3: Cyberpunk HUD 2099 (Dark)
     * Authentic chamfered/cut corners (zero triangles!), crisp 1.5dp tactical borders,
     * monospace typography, CHAMFERED_HUD bottom dock, TACTICAL_BORDERED_STRIP header,
     * dense compact layout, DOUBLE_DASHED_HUD dividers, TACTICAL_HUD_RING orb.
     */
    val cyberpunkHud: VenomDesignSystem = VenomDesignSystem(
        themeId = UiDesignTheme.CYBERPUNK_HUD.id,
        displayName = UiDesignTheme.CYBERPUNK_HUD.displayName,
        subtitle = UiDesignTheme.CYBERPUNK_HUD.subtitle,
        isDark = true,
        isHeroTheme = true,
        colors = buildVerifiedColors(
            isDark = true,
            background = Color(0xFF0A0812),
            surface = Color(0xFF141024),
            surfaceElevated = Color(0xFF1D1733),
            surfaceVariant = Color(0xFF231C3D),
            primary = Color(0xFFFACC15),
            secondary = Color(0xFF22D3EE),
            onBackgroundPref = Color(0xFFFEFCE8),
            onSurfacePref = Color(0xFFFEFCE8),
            onSurfaceMutedPref = Color(0xFFC4B5FD),
            outline = Color(0x88FACC15),
            outlineStrongPref = Color(0xFFFACC15),
            danger = Color(0xFFFB7185),
            success = Color(0xFF4ADE80)
        ),
        cardStyle = CardStyle(
            cornerRadius = 0.dp,
            cutCornerSize = 14.dp,
            borderWidth = 1.5.dp,
            elevation = 0.dp,
            hardOffsetShadowDp = 0.dp,
            surfaceStyle = SurfaceStyle.HUD_CHAMFERED,
            surfaceAlpha = 0.96f
        ),
        buttonStyle = ButtonStyle(
            cornerRadius = 0.dp,
            cutCornerSize = 10.dp,
            borderWidth = 1.5.dp,
            elevation = 0.dp,
            textTransform = VenomTextTransform.UPPERCASE,
            horizontalPadding = 16.dp,
            verticalPadding = 11.dp,
            isPill = false,
            useGlow = true
        ),
        navBarStyle = NavBarStyle.CHAMFERED_HUD,
        headerStyle = HeaderStyle.TACTICAL_BORDERED_STRIP,
        dividerStyle = DividerStyle.DOUBLE_DASHED_HUD,
        orbStyle = OrbStyle.TACTICAL_HUD_RING,
        typography = VenomTypographyTokens(VenomFontToken.MONOSPACE, titleWeight = 800, letterSpacingSp = 0.8f),
        spacing = VenomSpacingTokens(cardPadding = 12.dp, sectionSpacing = 10.dp)
    )

    /**
     * HERO 4: Neo-Brutalist Pop (Light)
     * Sharp 6dp corners, thick dark 2.5dp borders, solid 4dp x 4dp hard offset shadows (zero blur!),
     * bold heavy grotesque typography, FULL_WIDTH_FLAT bordered dock, flat bold header,
     * HEAVY_SOLID_BRUTAL dividers, BOLD_POP_FLAT orb.
     */
    val neoBrutalist: VenomDesignSystem = VenomDesignSystem(
        themeId = UiDesignTheme.NEO_BRUTALIST.id,
        displayName = UiDesignTheme.NEO_BRUTALIST.displayName,
        subtitle = UiDesignTheme.NEO_BRUTALIST.subtitle,
        isDark = false,
        isHeroTheme = true,
        colors = buildVerifiedColors(
            isDark = false,
            background = Color(0xFFFFF6DD),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFFFFBEB),
            surfaceVariant = Color(0xFFFEF08A),
            primary = Color(0xFF4338CA),
            secondary = Color(0xFFE11D48),
            onBackgroundPref = Color(0xFF111827),
            onSurfacePref = Color(0xFF111827),
            onSurfaceMutedPref = Color(0xFF374151),
            outline = Color(0xFF111827),
            outlineStrongPref = Color(0xFF111827),
            danger = Color(0xFFBE123C),
            success = Color(0xFF047857)
        ),
        cardStyle = CardStyle(
            cornerRadius = 6.dp,
            cutCornerSize = 0.dp,
            borderWidth = 2.5.dp,
            elevation = 0.dp,
            hardOffsetShadowDp = 4.dp,
            surfaceStyle = SurfaceStyle.BRUTALIST_FLAT,
            surfaceAlpha = 1.0f
        ),
        buttonStyle = ButtonStyle(
            cornerRadius = 6.dp,
            borderWidth = 2.5.dp,
            elevation = 0.dp,
            hardOffsetShadowDp = 3.dp,
            textTransform = VenomTextTransform.UPPERCASE,
            horizontalPadding = 18.dp,
            verticalPadding = 12.dp,
            isPill = false,
            useGlow = false
        ),
        navBarStyle = NavBarStyle.FULL_WIDTH_FLAT,
        headerStyle = HeaderStyle.FLAT_BORDERLESS,
        dividerStyle = DividerStyle.HEAVY_SOLID_BRUTAL,
        orbStyle = OrbStyle.BOLD_POP_FLAT,
        typography = VenomTypographyTokens(VenomFontToken.SANS, titleWeight = 800, letterSpacingSp = 0.3f),
        spacing = VenomSpacingTokens(cardPadding = 16.dp, sectionSpacing = 14.dp)
    )

    private fun fromStandardTheme(
        theme: UiDesignTheme,
        navBarStyle: NavBarStyle = if (theme.spec.isDark) NavBarStyle.FLOATING_PILL else NavBarStyle.ELEVATED_CLAY_DOCK,
        headerStyle: HeaderStyle = if (theme.spec.isDark) HeaderStyle.FLOATING_CIRCLES else HeaderStyle.CLAY_SOFT_RAISED,
        dividerStyle: DividerStyle = DividerStyle.HAIRLINE,
        orbStyle: OrbStyle = if (theme.spec.isDark) OrbStyle.LIQUID_GLASS else OrbStyle.SOFT_CLAY,
        fontToken: VenomFontToken = VenomFontToken.SANS,
        cutCornerDp: Dp = 0.dp,
        surfaceStyle: SurfaceStyle = if (theme.spec.isDark) SurfaceStyle.GLASS_FROSTED else SurfaceStyle.DEFAULT
    ): VenomDesignSystem {
        val s = theme.spec
        return VenomDesignSystem(
            themeId = theme.id,
            displayName = theme.displayName,
            subtitle = theme.subtitle,
            isDark = s.isDark,
            isHeroTheme = false,
            colors = buildVerifiedColors(
                isDark = s.isDark,
                background = s.bgTop,
                surface = s.surface,
                surfaceElevated = s.surfaceSoft,
                surfaceVariant = s.surfaceSoft,
                primary = s.accentPrimary,
                secondary = s.accentSecondary,
                onBackgroundPref = s.textPrimary,
                onSurfacePref = s.textPrimary,
                onSurfaceMutedPref = s.textSecondary,
                outline = s.borderColor,
                outlineStrongPref = s.accentPrimary
            ),
            cardStyle = CardStyle(
                cornerRadius = s.cornerRadiusDp.dp,
                cutCornerSize = cutCornerDp,
                borderWidth = s.borderWidthDp.dp,
                elevation = s.elevationDp.dp,
                surfaceStyle = surfaceStyle,
                surfaceAlpha = s.cardSurfaceAlpha
            ),
            buttonStyle = ButtonStyle(
                cornerRadius = s.buttonCornerRadiusDp.dp,
                cutCornerSize = if (cutCornerDp > 0.dp) (cutCornerDp.value * 0.7f).dp else 0.dp,
                borderWidth = if (s.isDark) 1.dp else 0.dp,
                elevation = s.elevationDp.coerceAtMost(6f).dp,
                isPill = s.buttonCornerRadiusDp >= 22
            ),
            navBarStyle = navBarStyle,
            headerStyle = headerStyle,
            dividerStyle = dividerStyle,
            orbStyle = orbStyle,
            typography = VenomTypographyTokens(fontToken, titleWeight = s.titleFontWeight, letterSpacingSp = 0f),
            spacing = VenomSpacingTokens(cardPadding = 16.dp, sectionSpacing = 12.dp)
        )
    }

    val all: List<VenomDesignSystem> by lazy {
        UiDesignTheme.entries.map { forTheme(it) }
    }

    fun forTheme(theme: UiDesignTheme): VenomDesignSystem = when (theme) {
        UiDesignTheme.DEFAULT_CLAY -> defaultClay
        UiDesignTheme.CLAYMORPHISM_PRO -> claymorphismPro
        UiDesignTheme.LIQUID_GLASS -> liquidGlass
        UiDesignTheme.CYBERPUNK_HUD -> cyberpunkHud
        UiDesignTheme.NEO_BRUTALIST -> neoBrutalist
        UiDesignTheme.MINIMALIST_OBSIDIAN -> fromStandardTheme(
            theme,
            navBarStyle = NavBarStyle.FULL_WIDTH_FLAT,
            headerStyle = HeaderStyle.FLAT_BORDERLESS,
            orbStyle = OrbStyle.LIQUID_GLASS
        )
        UiDesignTheme.ROYAL_GOLD -> fromStandardTheme(
            theme,
            fontToken = VenomFontToken.SERIF,
            orbStyle = OrbStyle.LIQUID_GLASS
        )
        UiDesignTheme.SYNTHWAVE_RETRO -> fromStandardTheme(
            theme,
            dividerStyle = DividerStyle.DOUBLE_DASHED_HUD,
            orbStyle = OrbStyle.TACTICAL_HUD_RING
        )
        UiDesignTheme.BIO_ORGANIC_ZEN -> fromStandardTheme(
            theme,
            dividerStyle = DividerStyle.NONE_SOFT_GAP,
            orbStyle = OrbStyle.SOFT_CLAY
        )
        UiDesignTheme.HOLO_MATRIX -> fromStandardTheme(
            theme,
            navBarStyle = NavBarStyle.CHAMFERED_HUD,
            headerStyle = HeaderStyle.TACTICAL_BORDERED_STRIP,
            dividerStyle = DividerStyle.DOUBLE_DASHED_HUD,
            orbStyle = OrbStyle.TACTICAL_HUD_RING,
            fontToken = VenomFontToken.MONOSPACE,
            cutCornerDp = 10.dp,
            surfaceStyle = SurfaceStyle.HUD_CHAMFERED
        )
        UiDesignTheme.ARCTIC_FROST -> fromStandardTheme(
            theme,
            navBarStyle = NavBarStyle.FLOATING_PILL,
            headerStyle = HeaderStyle.FLOATING_CIRCLES,
            surfaceStyle = SurfaceStyle.GLASS_FROSTED
        )
        UiDesignTheme.CRIMSON_STEALTH -> fromStandardTheme(
            theme,
            navBarStyle = NavBarStyle.CHAMFERED_HUD,
            headerStyle = HeaderStyle.TACTICAL_BORDERED_STRIP,
            cutCornerDp = 8.dp,
            surfaceStyle = SurfaceStyle.HUD_CHAMFERED
        )
        UiDesignTheme.SOLARIZED_PAPER -> fromStandardTheme(
            theme,
            navBarStyle = NavBarStyle.FULL_WIDTH_FLAT,
            headerStyle = HeaderStyle.FLAT_BORDERLESS,
            fontToken = VenomFontToken.SERIF,
            surfaceStyle = SurfaceStyle.DEFAULT
        )
    }

    fun forThemeId(id: String?): VenomDesignSystem = forTheme(UiDesignTheme.fromId(id))
}
