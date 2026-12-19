package com.venomai.free.overlay.edge

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

enum class EdgeMotionMode(val label: String) {
    RUNNING_DUAL_COMET("Dual Comet"),
    BREATHING_NEON("Breathing"),
    PRISM_SWEEP("Prism Sweep"),
    PULSE_CHASE("Pulse Chase"),
    ORBIT_WAVE("Orbit Wave"),
    AURORA_FLOW("Aurora Flow"),
    LIGHTNING_SPARK("Lightning"),
    CORNER_RADAR("Corner Radar"),
    LIQUID_RAINBOW("Liquid Rainbow"),
    CYBER_PULSE("Cyber Pulse"),
    // New true PathMeasure infinity-running multi-color modes
    INFINITY_PRISM_RUSH("Infinity Prism"),
    INFINITY_DUAL_BEAM("Infinity Dual Beam"),
    INFINITY_QUAD_CHASE("Infinity Quad Chase"),
    INFINITY_HYPER_LASER("Infinity Hyper Laser"),
    INFINITY_LIQUID_RIBBON("Infinity Ribbon")
}

@Serializable
enum class EdgeGlowDirection(val label: String) {
    CLOCKWISE("Clockwise"),
    REVERSE("Reverse"),
    DUAL_OPPOSITE("Dual Opposite")
}

data class EdgeAnimationStyle(
    val id: String,
    val name: String,
    val subtitle: String,
    val isPremium: Boolean = false,
    val colors: List<Color>,
    val motionMode: EdgeMotionMode
)

@Serializable
data class EdgeVisionSettings(
    val enabled: Boolean = true,
    val activeStyleId: String = EdgeStyleRegistry.DEFAULT_STYLE_ID,
    val savedPremiumStyleId: String? = null,
    val thicknessDp: Float = 3.5f,
    val speedMultiplier: Float = 0.65f,
    val glowIntensity: Float = 0.85f,
    val customPrimaryHex: Long? = null,
    val customSecondaryHex: Long? = null,
    val customTertiaryHex: Long? = null,
    val cornerRadiusOverrideDp: Float = -1f,
    val direction: EdgeGlowDirection = EdgeGlowDirection.CLOCKWISE,
    val triggerOnVoiceListening: Boolean = false,
    val notchCurveEnabled: Boolean = false,
    val cameraHaloSyncEnabled: Boolean = false
)

/**
 * 30 futuristic Screen Vision Edge Glow animations — 100% FREE across all plans (FREE / PRO / MAX).
 * First 10 styles are true PathMeasure multi-color Infinity-Running beams with auto hardware corner
 * and camera cutout halo sync.
 */
object EdgeStyleRegistry {
    const val DEFAULT_STYLE_ID = "venom_neon_edge"

    val styles: List<EdgeAnimationStyle> = listOf(
        // ==================== TOP 10 MULTI-COLOR INFINITY-RUNNING STYLES ====================
        EdgeAnimationStyle(
            id = "infinity_ultra_overdrive",
            name = "Ultra Spectrum Overdrive",
            subtitle = "Flagship 8-color infinity dual-wave runner",
            isPremium = false,
            colors = listOf(
                Color(0xFF00E5FF),
                Color(0xFF2979FF),
                Color(0xFF7C4DFF),
                Color(0xFFFF007F),
                Color(0xFFFF3D00),
                Color(0xFFFFD600),
                Color(0xFF00E676),
                Color(0xFF00E5FF)
            ),
            motionMode = EdgeMotionMode.INFINITY_PRISM_RUSH
        ),
        EdgeAnimationStyle(
            id = "infinity_prism_rush",
            name = "Infinity Prism Rush",
            subtitle = "Blended 7-color continuous racing beam",
            isPremium = false,
            colors = listOf(
                Color(0xFF00F5FF),
                Color(0xFF3D5AFE),
                Color(0xFFD500F9),
                Color(0xFFFF4081),
                Color(0xFFFF9100),
                Color(0xFF76FF03),
                Color(0xFF00F5FF)
            ),
            motionMode = EdgeMotionMode.INFINITY_PRISM_RUSH
        ),
        EdgeAnimationStyle(
            id = "infinity_rainbow_liquid",
            name = "Rainbow Liquid Chase",
            subtitle = "Dual opposite multi-spectrum liquid comets",
            isPremium = false,
            colors = listOf(
                Color(0xFFFF1744),
                Color(0xFFFF9100),
                Color(0xFFFFEA00),
                Color(0xFF00E676),
                Color(0xFF00E5FF),
                Color(0xFF651FFF),
                Color(0xFFFF4081),
                Color(0xFFFF1744)
            ),
            motionMode = EdgeMotionMode.INFINITY_DUAL_BEAM
        ),
        EdgeAnimationStyle(
            id = "infinity_cosmic_aurora",
            name = "Cosmic Aurora Stream",
            subtitle = "4-beam sapphire, teal, emerald & violet flow",
            isPremium = false,
            colors = listOf(
                Color(0xFF4285F4),
                Color(0xFF00E5FF),
                Color(0xFF1DE9B6),
                Color(0xFF9B72CB),
                Color(0xFFD96570),
                Color(0xFF4285F4)
            ),
            motionMode = EdgeMotionMode.INFINITY_QUAD_CHASE
        ),
        EdgeAnimationStyle(
            id = "infinity_cyber_symphony",
            name = "Cyber Neon Symphony",
            subtitle = "High-voltage lime, cyan, magenta & orange chase",
            isPremium = false,
            colors = listOf(
                Color(0xFFAEEA00),
                Color(0xFF00E5FF),
                Color(0xFFFF007F),
                Color(0xFFFF6D00),
                Color(0xFF7C4DFF),
                Color(0xFFAEEA00)
            ),
            motionMode = EdgeMotionMode.INFINITY_QUAD_CHASE
        ),
        EdgeAnimationStyle(
            id = "infinity_plasma_hyperflow",
            name = "Plasma Hyperflow",
            subtitle = "Razor-fast scarlet, magenta, cobalt & cyan laser",
            isPremium = false,
            colors = listOf(
                Color(0xFFFF1744),
                Color(0xFFE040FB),
                Color(0xFF3D5AFE),
                Color(0xFF00E5FF),
                Color(0xFFFFFFFF),
                Color(0xFFFF1744)
            ),
            motionMode = EdgeMotionMode.INFINITY_HYPER_LASER
        ),
        EdgeAnimationStyle(
            id = "infinity_solar_galaxy",
            name = "Solar Galaxy Orbit",
            subtitle = "Gold, coral, violet & turquoise infinity loop",
            isPremium = false,
            colors = listOf(
                Color(0xFFFFD600),
                Color(0xFFFF6E40),
                Color(0xFFE040FB),
                Color(0xFF3D5AFE),
                Color(0xFF18FFFF),
                Color(0xFFFFD600)
            ),
            motionMode = EdgeMotionMode.INFINITY_DUAL_BEAM
        ),
        EdgeAnimationStyle(
            id = "infinity_holo_ice_fire",
            name = "Hologram Ice & Fire",
            subtitle = "Opposing glacier cyan & ember scarlet beams",
            isPremium = false,
            colors = listOf(
                Color(0xFFE0F7FA),
                Color(0xFF00E5FF),
                Color(0xFF2962FF),
                Color(0xFFFF1744),
                Color(0xFFFF6D00),
                Color(0xFFFFD740),
                Color(0xFFE0F7FA)
            ),
            motionMode = EdgeMotionMode.INFINITY_HYPER_LASER
        ),
        EdgeAnimationStyle(
            id = "infinity_velvet_ribbon",
            name = "Velvet Neon Ribbon",
            subtitle = "Silky blended orchid, peach, mint & aqua wave",
            isPremium = false,
            colors = listOf(
                Color(0xFFEA80FC),
                Color(0xFFFF80AB),
                Color(0xFFFFD180),
                Color(0xFFB9F6CA),
                Color(0xFF84FFFF),
                Color(0xFF82B1FF),
                Color(0xFFEA80FC)
            ),
            motionMode = EdgeMotionMode.INFINITY_LIQUID_RIBBON
        ),
        EdgeAnimationStyle(
            id = "infinity_matrix_prism",
            name = "Matrix Prism Pulse",
            subtitle = "Digital neon green, aqua, blue & indigo runner",
            isPremium = false,
            colors = listOf(
                Color(0xFF00E676),
                Color(0xFF69F0AE),
                Color(0xFF18FFFF),
                Color(0xFF40C4FF),
                Color(0xFF536DFE),
                Color(0xFF76FF03),
                Color(0xFF00E676)
            ),
            motionMode = EdgeMotionMode.INFINITY_LIQUID_RIBBON
        ),

        // ==================== ORIGINAL 20 CLASSIC STYLES ====================
        EdgeAnimationStyle(
            id = DEFAULT_STYLE_ID,
            name = "Venom Neon Edge",
            subtitle = "Signature cyan-blue-green running neon",
            isPremium = false,
            colors = listOf(Color(0xFF00E5FF), Color(0xFF2979FF), Color(0xFF39FF14), Color(0xFF00E5FF)),
            motionMode = EdgeMotionMode.RUNNING_DUAL_COMET
        ),
        EdgeAnimationStyle(
            id = "gemini_aurora_flow",
            name = "Gemini Aurora Flow",
            subtitle = "Smooth sapphire, violet & cyan aurora ribbon",
            isPremium = false,
            colors = listOf(Color(0xFF4285F4), Color(0xFF9B72CB), Color(0xFFD96570), Color(0xFF00E5FF), Color(0xFF4285F4)),
            motionMode = EdgeMotionMode.AURORA_FLOW
        ),
        EdgeAnimationStyle(
            id = "cyber_crimson",
            name = "Cyber Crimson",
            subtitle = "High-voltage red & magenta laser sweep",
            isPremium = false,
            colors = listOf(Color(0xFFFF1744), Color(0xFFFF007F), Color(0xFFFF6D00), Color(0xFFFF1744)),
            motionMode = EdgeMotionMode.PULSE_CHASE
        ),
        EdgeAnimationStyle(
            id = "electric_violet",
            name = "Electric Violet",
            subtitle = "Ultraviolet & neon purple dual orbit",
            isPremium = false,
            colors = listOf(Color(0xFF7C4DFF), Color(0xFFD500F9), Color(0xFF00E5FF), Color(0xFF7C4DFF)),
            motionMode = EdgeMotionMode.ORBIT_WAVE
        ),
        EdgeAnimationStyle(
            id = "solar_gold",
            name = "Solar Gold",
            subtitle = "Liquid gold & amber plasma streak",
            isPremium = false,
            colors = listOf(Color(0xFFFFD600), Color(0xFFFF9100), Color(0xFFFFEA00), Color(0xFFFFD600)),
            motionMode = EdgeMotionMode.RUNNING_DUAL_COMET
        ),
        EdgeAnimationStyle(
            id = "matrix_emerald",
            name = "Matrix Emerald",
            subtitle = "Digital emerald & lime code pulse",
            isPremium = false,
            colors = listOf(Color(0xFF00E676), Color(0xFF1DE9B6), Color(0xFF76FF03), Color(0xFF00E676)),
            motionMode = EdgeMotionMode.PULSE_CHASE
        ),
        EdgeAnimationStyle(
            id = "plasma_magenta",
            name = "Plasma Magenta",
            subtitle = "Hot pink & neon rose plasma wave",
            isPremium = false,
            colors = listOf(Color(0xFFFF4081), Color(0xFFE040FB), Color(0xFF7C4DFF), Color(0xFFFF4081)),
            motionMode = EdgeMotionMode.ORBIT_WAVE
        ),
        EdgeAnimationStyle(
            id = "arctic_ice",
            name = "Arctic Ice",
            subtitle = "Frost white & glacier cyan shimmer",
            isPremium = false,
            colors = listOf(Color(0xFFE0F7FA), Color(0xFF18FFFF), Color(0xFF40C4FF), Color(0xFFE0F7FA)),
            motionMode = EdgeMotionMode.BREATHING_NEON
        ),
        EdgeAnimationStyle(
            id = "inferno_pulse",
            name = "Inferno Pulse",
            subtitle = "Blazing ember orange & scarlet flow",
            isPremium = false,
            colors = listOf(Color(0xFFFF3D00), Color(0xFFFF9100), Color(0xFFFFD740), Color(0xFFFF3D00)),
            motionMode = EdgeMotionMode.RUNNING_DUAL_COMET
        ),
        EdgeAnimationStyle(
            id = "galaxy_nebula",
            name = "Galaxy Nebula",
            subtitle = "Deep cosmos indigo, violet & starlight",
            isPremium = false,
            colors = listOf(Color(0xFF3D5AFE), Color(0xFFAA00FF), Color(0xFF00B0FF), Color(0xFF3D5AFE)),
            motionMode = EdgeMotionMode.ORBIT_WAVE
        ),
        EdgeAnimationStyle(
            id = "hologram_prism",
            name = "Hologram Prism",
            subtitle = "Full-spectrum iridescent rainbow loop",
            isPremium = false,
            colors = listOf(
                Color(0xFF00E5FF),
                Color(0xFF39FF14),
                Color(0xFFFFEA00),
                Color(0xFFFF1744),
                Color(0xFFD500F9),
                Color(0xFF00E5FF)
            ),
            motionMode = EdgeMotionMode.PRISM_SWEEP
        ),
        EdgeAnimationStyle(
            id = "liquid_chrome",
            name = "Liquid Chrome",
            subtitle = "Polished silver & titanium specular sweep",
            isPremium = false,
            colors = listOf(Color(0xFFFFFFFF), Color(0xFF90A4AE), Color(0xFFCFD8DC), Color(0xFFFFFFFF)),
            motionMode = EdgeMotionMode.BREATHING_NEON
        ),
        EdgeAnimationStyle(
            id = "lightning_arc",
            name = "Lightning Arc",
            subtitle = "High-energy electric blue & white spark surge",
            isPremium = false,
            colors = listOf(Color(0xFFFFFFFF), Color(0xFF00E5FF), Color(0xFF2962FF), Color(0xFFE1F5FE), Color(0xFFFFFFFF)),
            motionMode = EdgeMotionMode.LIGHTNING_SPARK
        ),
        EdgeAnimationStyle(
            id = "corner_radar_cyan",
            name = "Corner Radar",
            subtitle = "Precision cyber scanner sweeping all 4 corners",
            isPremium = false,
            colors = listOf(Color(0xFF00E5FF), Color(0xFF00BFA5), Color(0xFF18FFFF), Color(0xFF00E5FF)),
            motionMode = EdgeMotionMode.CORNER_RADAR
        ),
        EdgeAnimationStyle(
            id = "liquid_rainbow",
            name = "Liquid Rainbow",
            subtitle = "Fluid multi-spectrum glassmorphic wave",
            isPremium = false,
            colors = listOf(
                Color(0xFFFF4081),
                Color(0xFFFFAB40),
                Color(0xFF69F0AE),
                Color(0xFF40C4FF),
                Color(0xFFE040FB),
                Color(0xFFFF4081)
            ),
            motionMode = EdgeMotionMode.LIQUID_RAINBOW
        ),
        EdgeAnimationStyle(
            id = "cyber_heartbeat",
            name = "Cyber Heartbeat",
            subtitle = "Rhythmic dual-band crimson & cyan pulse",
            isPremium = false,
            colors = listOf(Color(0xFFFF1744), Color(0xFF00E5FF), Color(0xFFFF4081), Color(0xFFFF1744)),
            motionMode = EdgeMotionMode.CYBER_PULSE
        ),
        EdgeAnimationStyle(
            id = "sunset_aurora",
            name = "Sunset Aurora",
            subtitle = "Warm coral, peach & magenta silk glow",
            isPremium = false,
            colors = listOf(Color(0xFFFF6E40), Color(0xFFFF4081), Color(0xFFFFD180), Color(0xFFE040FB), Color(0xFFFF6E40)),
            motionMode = EdgeMotionMode.AURORA_FLOW
        ),
        EdgeAnimationStyle(
            id = "midnight_sapphire",
            name = "Midnight Sapphire",
            subtitle = "Deep royal blue & ice diamond radar scan",
            isPremium = false,
            colors = listOf(Color(0xFF1A237E), Color(0xFF2979FF), Color(0xFF80D8FF), Color(0xFF1A237E)),
            motionMode = EdgeMotionMode.CORNER_RADAR
        ),
        EdgeAnimationStyle(
            id = "toxic_acid_volt",
            name = "Toxic Acid Volt",
            subtitle = "Neon lime & electric yellow lightning edge",
            isPremium = false,
            colors = listOf(Color(0xFFAEEA00), Color(0xFF00E676), Color(0xFFFFFF00), Color(0xFFAEEA00)),
            motionMode = EdgeMotionMode.LIGHTNING_SPARK
        ),
        EdgeAnimationStyle(
            id = "hypernova_spectrum",
            name = "Hypernova Spectrum",
            subtitle = "Ultra-vibrant prism & violet cosmic wave",
            isPremium = false,
            colors = listOf(
                Color(0xFF7C4DFF),
                Color(0xFF00E5FF),
                Color(0xFF00E676),
                Color(0xFFFFD600),
                Color(0xFFFF1744),
                Color(0xFF7C4DFF)
            ),
            motionMode = EdgeMotionMode.LIQUID_RAINBOW
        )
    )

    fun findByIdOrName(query: String?): EdgeAnimationStyle? {
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return styles.firstOrNull {
            it.id.equals(q, ignoreCase = true) ||
                it.name.equals(q, ignoreCase = true) ||
                it.name.lowercase().contains(q) ||
                it.id.replace("_", " ").contains(q)
        }
    }

    fun getOrDefault(styleId: String?): EdgeAnimationStyle =
        styles.firstOrNull { it.id == styleId } ?: styles.first()
}
