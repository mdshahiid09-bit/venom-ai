package com.venomai.free.data.model

import androidx.compose.ui.graphics.Color

/**
 * Phase 3: Full-App UI/UX Design System specification applied via CompositionLocalProvider
 * and reactive VenomColors / ClayColors. Free plan uses DEFAULT_CLAY; all 12 curated themes
 * below are Paid-Only (PRO / MAX) with verified high foreground/background contrast.
 */
data class VenomUiThemeSpec(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val isPremium: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val surface: Color,
    val surfaceSoft: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val borderColor: Color,
    val cornerRadiusDp: Int,
    // Real Design System geometry, finish, elevation & typography tokens
    val borderWidthDp: Float = 1.0f,
    val elevationDp: Float = 6.0f,
    val cardSurfaceAlpha: Float = 1.0f,
    val buttonCornerRadiusDp: Int = cornerRadiusDp,
    val titleFontWeight: Int = 700,
    val iconTint: Color = textPrimary,
    val outlineVariant: Color = borderColor.copy(alpha = 0.55f)
)

enum class UiDesignTheme(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isPremium: Boolean,
    val spec: VenomUiThemeSpec
) {
    DEFAULT_CLAY(
        id = "default_clay",
        displayName = "Default Clay",
        subtitle = "Signature Venom Ai soft pastel 3D Claymorphism",
        isPremium = false,
        spec = VenomUiThemeSpec(
            id = "default_clay",
            displayName = "Default Clay",
            subtitle = "Signature Venom Ai soft pastel 3D Claymorphism",
            isDark = false,
            isPremium = false,
            bgTop = Color(0xFFEEF1FB),
            bgBottom = Color(0xFFDCE3F6),
            surface = Color(0xFFF8FAFF),
            surfaceSoft = Color(0xFFEEF3FD),
            accentPrimary = Color(0xFF5B7CFA),
            accentSecondary = Color(0xFF0EA5E9),
            textPrimary = Color(0xFF2B3350),
            textSecondary = Color(0xFF5D6A8A),
            borderColor = Color(0x665B7CFA),
            cornerRadiusDp = 28,
            borderWidthDp = 1.0f, elevationDp = 8.0f, cardSurfaceAlpha = 1.0f, buttonCornerRadiusDp = 28, titleFontWeight = 700
        )
    ),
    CLAYMORPHISM_PRO(
        id = "claymorphism_pro",
        displayName = "3D Claymorphism Pro",
        subtitle = "Sculpted soft-pearl clay depth with vivid cobalt accents",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "claymorphism_pro",
            displayName = "3D Claymorphism Pro",
            subtitle = "Sculpted soft-pearl clay depth with vivid cobalt accents",
            isDark = false,
            isPremium = true,
            bgTop = Color(0xFFE7EEFF),
            bgBottom = Color(0xFFD2DEFA),
            surface = Color(0xFFFFFFFF),
            surfaceSoft = Color(0xFFEBF2FF),
            accentPrimary = Color(0xFF3B5BDB),
            accentSecondary = Color(0xFF0CA678),
            textPrimary = Color(0xFF1A2238),
            textSecondary = Color(0xFF4A5878),
            borderColor = Color(0x773B5BDB),
            cornerRadiusDp = 30,
            borderWidthDp = 1.0f, elevationDp = 12.0f, cardSurfaceAlpha = 1.0f, buttonCornerRadiusDp = 30, titleFontWeight = 700
        )
    ),
    LIQUID_GLASS(
        id = "liquid_glass",
        displayName = "Liquid Glassmorphism",
        subtitle = "Translucent frosted sapphire panels with luminous cyan edges",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "liquid_glass",
            displayName = "Liquid Glassmorphism",
            subtitle = "Translucent frosted sapphire panels with luminous cyan edges",
            isDark = true,
            isPremium = true,
            bgTop = Color(0xFF071326),
            bgBottom = Color(0xFF0E2242),
            surface = Color(0xFF13294B),
            surfaceSoft = Color(0xFF19355E),
            accentPrimary = Color(0xFF38BDF8),
            accentSecondary = Color(0xFF818CF8),
            textPrimary = Color(0xFFF0F9FF),
            textSecondary = Color(0xFFBAE6FD),
            borderColor = Color(0x8838BDF8),
            cornerRadiusDp = 24,
            borderWidthDp = 1.0f, elevationDp = 4.0f, cardSurfaceAlpha = 0.80f, buttonCornerRadiusDp = 24, titleFontWeight = 600
        )
    ),
    CYBERPUNK_HUD(
        id = "cyberpunk_hud",
        displayName = "Cyberpunk HUD 2099",
        subtitle = "Sharp neon yellow & magenta tactical night-city cockpit",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "cyberpunk_hud",
            displayName = "Cyberpunk HUD 2099",
            subtitle = "Sharp neon yellow & magenta tactical night-city cockpit",
            isDark = true,
            isPremium = true,
            bgTop = Color(0xFF090614),
            bgBottom = Color(0xFF170B2B),
            surface = Color(0xFF1C1033),
            surfaceSoft = Color(0xFF251642),
            accentPrimary = Color(0xFFFACC15),
            accentSecondary = Color(0xFFEC4899),
            textPrimary = Color(0xFFFEFCE8),
            textSecondary = Color(0xFFF9A8D4),
            borderColor = Color(0x99FACC15),
            cornerRadiusDp = 12,
            borderWidthDp = 1.6f, elevationDp = 3.0f, cardSurfaceAlpha = 0.95f, buttonCornerRadiusDp = 6, titleFontWeight = 800
        )
    ),
    MINIMALIST_OBSIDIAN(
        id = "minimalist_obsidian",
        displayName = "Minimalist Obsidian",
        subtitle = "Pure OLED charcoal monolith with crisp silver typography",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "minimalist_obsidian",
            displayName = "Minimalist Obsidian",
            subtitle = "Pure OLED charcoal monolith with crisp silver typography",
            isDark = true,
            isPremium = true,
            bgTop = Color(0xFF09090B),
            bgBottom = Color(0xFF121216),
            surface = Color(0xFF18181B),
            surfaceSoft = Color(0xFF222227),
            accentPrimary = Color(0xFFE4E4E7),
            accentSecondary = Color(0xFF38BDF8),
            textPrimary = Color(0xFFFAFAFA),
            textSecondary = Color(0xFFA1A1AA),
            borderColor = Color(0x5552525B),
            cornerRadiusDp = 18,
            borderWidthDp = 0.8f, elevationDp = 2.0f, cardSurfaceAlpha = 0.98f, buttonCornerRadiusDp = 12, titleFontWeight = 600
        )
    ),
    ROYAL_GOLD(
        id = "royal_gold",
        displayName = "Royal Gold Luxury",
        subtitle = "Deep velvet onyx paired with champagne gold highlights",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "royal_gold",
            displayName = "Royal Gold Luxury",
            subtitle = "Deep velvet onyx paired with champagne gold highlights",
            isDark = true,
            isPremium = true,
            bgTop = Color(0xFF120F0A),
            bgBottom = Color(0xFF1E1810),
            surface = Color(0xFF261F15),
            surfaceSoft = Color(0xFF30271B),
            accentPrimary = Color(0xFFF59E0B),
            accentSecondary = Color(0xFFFDE68A),
            textPrimary = Color(0xFFFFFBEB),
            textSecondary = Color(0xFFFCD34D),
            borderColor = Color(0x88F59E0B),
            cornerRadiusDp = 22,
            borderWidthDp = 1.2f, elevationDp = 8.0f, cardSurfaceAlpha = 0.96f, buttonCornerRadiusDp = 18, titleFontWeight = 700
        )
    ),
    NEO_BRUTALIST(
        id = "neo_brutalist",
        displayName = "Neo-Brutalist Pop",
        subtitle = "Bold high-contrast cream canvas with punchy indigo & coral",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "neo_brutalist",
            displayName = "Neo-Brutalist Pop",
            subtitle = "Bold high-contrast cream canvas with punchy indigo & coral",
            isDark = false,
            isPremium = true,
            bgTop = Color(0xFFFFF8E7),
            bgBottom = Color(0xFFFEF0C7),
            surface = Color(0xFFFFFFFF),
            surfaceSoft = Color(0xFFFFFBEB),
            accentPrimary = Color(0xFF4F46E5),
            accentSecondary = Color(0xFFF43F5E),
            textPrimary = Color(0xFF111827),
            textSecondary = Color(0xFF374151),
            borderColor = Color(0xCC111827),
            cornerRadiusDp = 10,
            borderWidthDp = 2.4f, elevationDp = 0.0f, cardSurfaceAlpha = 1.0f, buttonCornerRadiusDp = 6, titleFontWeight = 800
        )
    ),
    SYNTHWAVE_RETRO(
        id = "synthwave_retro",
        displayName = "Synthwave Retro",
        subtitle = "1980s outrun twilight purple with laser pink & cyan glow",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "synthwave_retro",
            displayName = "Synthwave Retro",
            subtitle = "1980s outrun twilight purple with laser pink & cyan glow",
            isDark = true,
            isPremium = true,
            bgTop = Color(0xFF140A2E),
            bgBottom = Color(0xFF2A0F4D),
            surface = Color(0xFF24124A),
            surfaceSoft = Color(0xFF311961),
            accentPrimary = Color(0xFFF472B6),
            accentSecondary = Color(0xFF22D3EE),
            textPrimary = Color(0xFFFDF2F8),
            textSecondary = Color(0xFFFBCFE8),
            borderColor = Color(0x88F472B6),
            cornerRadiusDp = 20,
            borderWidthDp = 1.4f, elevationDp = 7.0f, cardSurfaceAlpha = 0.92f, buttonCornerRadiusDp = 14, titleFontWeight = 700
        )
    ),
    BIO_ORGANIC_ZEN(
        id = "bio_organic_zen",
        displayName = "Bio-Organic Zen",
        subtitle = "Calm botanical sage & warm stone surfaces for focus",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "bio_organic_zen",
            displayName = "Bio-Organic Zen",
            subtitle = "Calm botanical sage & warm stone surfaces for focus",
            isDark = false,
            isPremium = true,
            bgTop = Color(0xFFECFDF5),
            bgBottom = Color(0xFFD1FAE5),
            surface = Color(0xFFF7FEF9),
            surfaceSoft = Color(0xFFE6F9EE),
            accentPrimary = Color(0xFF059669),
            accentSecondary = Color(0xFF0D9488),
            textPrimary = Color(0xFF064E3B),
            textSecondary = Color(0xFF047857),
            borderColor = Color(0x66059669),
            cornerRadiusDp = 26,
            borderWidthDp = 1.0f, elevationDp = 6.0f, cardSurfaceAlpha = 0.97f, buttonCornerRadiusDp = 26, titleFontWeight = 600
        )
    ),
    HOLO_MATRIX(
        id = "holo_matrix",
        displayName = "Holo-Matrix Sci-Fi",
        subtitle = "Deep terminal green grid with neon emerald telemetry accents",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "holo_matrix",
            displayName = "Holo-Matrix Sci-Fi",
            subtitle = "Deep terminal green grid with neon emerald telemetry accents",
            isDark = true,
            isPremium = true,
            bgTop = Color(0xFF02140D),
            bgBottom = Color(0xFF062618),
            surface = Color(0xFF0A2E1F),
            surfaceSoft = Color(0xFF0F3D29),
            accentPrimary = Color(0xFF22C55E),
            accentSecondary = Color(0xFF4ADE80),
            textPrimary = Color(0xFFECFDF5),
            textSecondary = Color(0xFF86EFAC),
            borderColor = Color(0x8822C55E),
            cornerRadiusDp = 14,
            borderWidthDp = 1.4f, elevationDp = 3.0f, cardSurfaceAlpha = 0.94f, buttonCornerRadiusDp = 8, titleFontWeight = 700
        )
    ),
    ARCTIC_FROST(
        id = "arctic_frost",
        displayName = "Arctic Frost",
        subtitle = "Crisp glacial ice white with polar blue crystalline clarity",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "arctic_frost",
            displayName = "Arctic Frost",
            subtitle = "Crisp glacial ice white with polar blue crystalline clarity",
            isDark = false,
            isPremium = true,
            bgTop = Color(0xFFF0F9FF),
            bgBottom = Color(0xFFE0F2FE),
            surface = Color(0xFFFFFFFF),
            surfaceSoft = Color(0xFFF0F9FF),
            accentPrimary = Color(0xFF0284C7),
            accentSecondary = Color(0xFF06B6D4),
            textPrimary = Color(0xFF0C4A6E),
            textSecondary = Color(0xFF0369A1),
            borderColor = Color(0x660284C7),
            cornerRadiusDp = 24,
            borderWidthDp = 1.0f, elevationDp = 5.0f, cardSurfaceAlpha = 0.88f, buttonCornerRadiusDp = 20, titleFontWeight = 600
        )
    ),
    CRIMSON_STEALTH(
        id = "crimson_stealth",
        displayName = "Crimson Stealth",
        subtitle = "Matte stealth fighter black with tactical ruby red accents",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "crimson_stealth",
            displayName = "Crimson Stealth",
            subtitle = "Matte stealth fighter black with tactical ruby red accents",
            isDark = true,
            isPremium = true,
            bgTop = Color(0xFF14080B),
            bgBottom = Color(0xFF220D12),
            surface = Color(0xFF291117),
            surfaceSoft = Color(0xFF35161E),
            accentPrimary = Color(0xFFF43F5E),
            accentSecondary = Color(0xFFFB7185),
            textPrimary = Color(0xFFFFF1F2),
            textSecondary = Color(0xFFFDA4AF),
            borderColor = Color(0x88F43F5E),
            cornerRadiusDp = 16,
            borderWidthDp = 1.3f, elevationDp = 4.0f, cardSurfaceAlpha = 0.96f, buttonCornerRadiusDp = 10, titleFontWeight = 700
        )
    ),
    SOLARIZED_PAPER(
        id = "solarized_paper",
        displayName = "Solarized Paper",
        subtitle = "Warm eye-friendly parchment tones for distraction-free reading",
        isPremium = true,
        spec = VenomUiThemeSpec(
            id = "solarized_paper",
            displayName = "Solarized Paper",
            subtitle = "Warm eye-friendly parchment tones for distraction-free reading",
            isDark = false,
            isPremium = true,
            bgTop = Color(0xFFFDF6E3),
            bgBottom = Color(0xFFEEE8D5),
            surface = Color(0xFFFFFBF0),
            surfaceSoft = Color(0xFFF5EFDC),
            accentPrimary = Color(0xFF268BD2),
            accentSecondary = Color(0xFFB58900),
            textPrimary = Color(0xFF073642),
            textSecondary = Color(0xFF586E75),
            borderColor = Color(0x66268BD2),
            cornerRadiusDp = 20,
            borderWidthDp = 1.0f, elevationDp = 3.0f, cardSurfaceAlpha = 1.0f, buttonCornerRadiusDp = 14, titleFontWeight = 600
        )
    );

    companion object {
        val DEFAULT: UiDesignTheme = DEFAULT_CLAY
        val paidThemes: List<UiDesignTheme> = entries.filter { it.isPremium }

        fun fromId(id: String?): UiDesignTheme {
            if (id.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: DEFAULT
        }

        fun resolveByQuery(raw: String?): UiDesignTheme? {
            val cleaned = raw?.trim()?.lowercase().orEmpty()
            if (cleaned.isEmpty()) return null
            val norm = cleaned.replace(Regex("""[\s-]+"""), "_")
            entries.firstOrNull {
                it.id.equals(norm, ignoreCase = true) ||
                    it.displayName.equals(cleaned, ignoreCase = true)
            }?.let { return it }

            return when {
                cleaned.contains("default") || cleaned == "reset" -> DEFAULT_CLAY
                cleaned.contains("clay") -> CLAYMORPHISM_PRO
                cleaned.contains("liquid") || cleaned.contains("glass") -> LIQUID_GLASS
                cleaned.contains("cyberpunk") || cleaned.contains("2099") -> CYBERPUNK_HUD
                cleaned.contains("obsidian") || cleaned.contains("minimalist") -> MINIMALIST_OBSIDIAN
                cleaned.contains("royal") || cleaned.contains("gold") || cleaned.contains("luxury") -> ROYAL_GOLD
                cleaned.contains("brutalist") || cleaned.contains("pop") -> NEO_BRUTALIST
                cleaned.contains("synthwave") || cleaned.contains("retro") -> SYNTHWAVE_RETRO
                cleaned.contains("organic") || cleaned.contains("zen") || cleaned.contains("green") -> BIO_ORGANIC_ZEN
                cleaned.contains("matrix") || cleaned.contains("holo") || cleaned.contains("sci-fi") -> HOLO_MATRIX
                cleaned.contains("arctic") || cleaned.contains("frost") || cleaned.contains("ice") -> ARCTIC_FROST
                cleaned.contains("crimson") || cleaned.contains("stealth") || cleaned.contains("red") -> CRIMSON_STEALTH
                cleaned.contains("solarized") || cleaned.contains("paper") -> SOLARIZED_PAPER
                else -> null
            }
        }
    }
}
