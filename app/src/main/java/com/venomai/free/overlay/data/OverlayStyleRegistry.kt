package com.venomai.free.overlay.data

import androidx.compose.ui.graphics.Color
import com.venomai.free.overlay.ui.styles.AuroraWaveStyleRenderer
import com.venomai.free.overlay.ui.styles.CyberPulseStyleRenderer
import com.venomai.free.overlay.ui.styles.GalaxyNebulaStyleRenderer
import com.venomai.free.overlay.ui.styles.GlassFrostStyleRenderer
import com.venomai.free.overlay.ui.styles.HoloOrbStyleRenderer
import com.venomai.free.overlay.ui.styles.LiquidMetalStyleRenderer
import com.venomai.free.overlay.ui.styles.MatrixCodeStyleRenderer
import com.venomai.free.overlay.ui.styles.MinimalMonoStyleRenderer
import com.venomai.free.overlay.ui.styles.PlasmaFireStyleRenderer
import com.venomai.free.overlay.ui.styles.RetroTerminalStyleRenderer
import com.venomai.free.overlay.ui.styles.VenomNeonStyleRenderer

/**
 * Registry of all 11 Voice Bottom Sheet Overlay styles:
 * - 1 Default Free + Paid style: Venom Neon
 * - 10 Paid-only Premium styles
 */
object OverlayStyleRegistry {

    const val DEFAULT_STYLE_ID = "venom_neon"

    val styles: List<OverlayStyle> = listOf(
        OverlayStyle(
            id = DEFAULT_STYLE_ID,
            name = "Venom Neon",
            tagline = "Default cyan-blue-green neon glass sheet",
            isPremium = false,
            previewColors = listOf(Color(0xFF00E5FF), Color(0xFF2979FF), Color(0xFF39FF14)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFF00E5FF,
                secondaryColorHex = 0xFF2979FF,
                accentColorHex = 0xFF39FF14
            ),
            renderer = { params -> VenomNeonStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "cyber_pulse",
            name = "Cyber Pulse",
            tagline = "Red/magenta neon, hexagon mic & glitch lines",
            isPremium = true,
            previewColors = listOf(Color(0xFFFF1744), Color(0xFFFF007F), Color(0xFFFFD600)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFFFF1744,
                secondaryColorHex = 0xFFFF007F,
                accentColorHex = 0xFFFFD600,
                cornerRadiusDp = 24f
            ),
            renderer = { params -> CyberPulseStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "glass_frost",
            name = "Glass Frost",
            tagline = "Light frosted glassmorphism with pastel orb",
            isPremium = true,
            previewColors = listOf(Color(0xFF60A5FA), Color(0xFFF472B6), Color(0xFFE0F2FE)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFF60A5FA,
                secondaryColorHex = 0xFFF472B6,
                accentColorHex = 0xFF38BDF8,
                cornerRadiusDp = 34f
            ),
            renderer = { params -> GlassFrostStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "matrix_code",
            name = "Matrix Code",
            tagline = "Black + falling green code rain & terminal",
            isPremium = true,
            previewColors = listOf(Color(0xFF00E676), Color(0xFF1B5E20), Color(0xFF76FF03)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFF00E676,
                secondaryColorHex = 0xFF1B5E20,
                accentColorHex = 0xFF76FF03,
                cornerRadiusDp = 18f
            ),
            renderer = { params -> MatrixCodeStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "aurora_wave",
            name = "Aurora Wave",
            tagline = "Flowing northern lights gradient & sine waves",
            isPremium = true,
            previewColors = listOf(Color(0xFF2DD4BF), Color(0xFF8B5CF6), Color(0xFF34D399)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFF2DD4BF,
                secondaryColorHex = 0xFF8B5CF6,
                accentColorHex = 0xFF34D399
            ),
            renderer = { params -> AuroraWaveStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "holo_orb",
            name = "Holo Orb",
            tagline = "3D holographic sphere with orbital rings",
            isPremium = true,
            previewColors = listOf(Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFFEC4899)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFF22D3EE,
                secondaryColorHex = 0xFF6366F1,
                accentColorHex = 0xFFEC4899
            ),
            renderer = { params -> HoloOrbStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "minimal_mono",
            name = "Minimal Mono",
            tagline = "Clean black/white, thin lines, zero glow",
            isPremium = true,
            previewColors = listOf(Color(0xFFFFFFFF), Color(0xFFA1A1AA), Color(0xFF18181B)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFFFFFFFF,
                secondaryColorHex = 0xFFA1A1AA,
                accentColorHex = 0xFFD4D4D8,
                glowIntensity = 0f,
                borderThicknessDp = 1f,
                cornerRadiusDp = 24f,
                sheetHeight = OverlaySheetHeight.SMALL
            ),
            renderer = { params -> MinimalMonoStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "plasma_fire",
            name = "Plasma Fire",
            tagline = "Orange/yellow reactive fire particles",
            isPremium = true,
            previewColors = listOf(Color(0xFFFF6D00), Color(0xFFFFD600), Color(0xFFFF3D00)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFFFF6D00,
                secondaryColorHex = 0xFFFFD600,
                accentColorHex = 0xFFFF3D00
            ),
            renderer = { params -> PlasmaFireStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "galaxy_nebula",
            name = "Galaxy Nebula",
            tagline = "Deep space, twinkling stars & orbiting nebula",
            isPremium = true,
            previewColors = listOf(Color(0xFFA855F7), Color(0xFF38BDF8), Color(0xFFF472B6)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFFA855F7,
                secondaryColorHex = 0xFF38BDF8,
                accentColorHex = 0xFFF472B6
            ),
            renderer = { params -> GalaxyNebulaStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "retro_terminal",
            name = "Retro Terminal",
            tagline = "Amber CRT scanlines & monospace console",
            isPremium = true,
            previewColors = listOf(Color(0xFFF59E0B), Color(0xFFFBBF24), Color(0xFF78350F)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFFF59E0B,
                secondaryColorHex = 0xFFD97706,
                accentColorHex = 0xFFFBBF24,
                cornerRadiusDp = 14f
            ),
            renderer = { params -> RetroTerminalStyleRenderer(params) }
        ),
        OverlayStyle(
            id = "liquid_metal",
            name = "Liquid Metal",
            tagline = "Chrome/silver rippling blob mic",
            isPremium = true,
            previewColors = listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF38BDF8)),
            defaultConfig = StyleCustomization(
                primaryColorHex = 0xFFE2E8F0,
                secondaryColorHex = 0xFF94A3B8,
                accentColorHex = 0xFF38BDF8
            ),
            renderer = { params -> LiquidMetalStyleRenderer(params) }
        )
    )

    fun getOrDefault(styleId: String?): OverlayStyle =
        styles.firstOrNull { it.id == styleId } ?: styles.first()

    fun findByIdOrName(query: String?): OverlayStyle? {
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return styles.firstOrNull {
            it.id.equals(q, ignoreCase = true) ||
                it.name.equals(q, ignoreCase = true) ||
                it.name.lowercase().contains(q) ||
                it.id.replace("_", " ").contains(q)
        }
    }
}
