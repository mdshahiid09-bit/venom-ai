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
    CYBER_PULSE("Cyber Pulse")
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
    val speedMultiplier: Float = 1.0f,
    val glowIntensity: Float = 0.85f,
    val customPrimaryHex: Long? = null,
    val customSecondaryHex: Long? = null,
    val customTertiaryHex: Long? = null,
    val cornerRadiusOverrideDp: Float = -1f,
    val direction: EdgeGlowDirection = EdgeGlowDirection.CLOCKWISE,
    val triggerOnVoiceListening: Boolean = false
)

/**
 * 20 futuristic Screen Vision Edge Glow animations — 100% FREE across all plans (FREE / PRO / MAX).
 */
object EdgeStyleRegistry {
    const val DEFAULT_STYLE_ID = "venom_neon_edge"

    val styles: List<EdgeAnimationStyle> = listOf(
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
