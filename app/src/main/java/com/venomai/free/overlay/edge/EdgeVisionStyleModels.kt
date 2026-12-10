package com.venomai.free.overlay.edge

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

enum class EdgeMotionMode {
    RUNNING_DUAL_COMET,
    BREATHING_NEON,
    PRISM_SWEEP,
    PULSE_CHASE,
    ORBIT_WAVE
}

data class EdgeAnimationStyle(
    val id: String,
    val name: String,
    val subtitle: String,
    val isPremium: Boolean,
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
    val customPrimaryHex: Long? = null
)

object EdgeStyleRegistry {
    const val DEFAULT_STYLE_ID = "venom_neon_edge"

    val styles: List<EdgeAnimationStyle> = listOf(
        EdgeAnimationStyle(
            id = DEFAULT_STYLE_ID,
            name = "Venom Neon Edge",
            subtitle = "Default free cyan-blue-green running neon",
            isPremium = false,
            colors = listOf(Color(0xFF00E5FF), Color(0xFF2979FF), Color(0xFF39FF14), Color(0xFF00E5FF)),
            motionMode = EdgeMotionMode.RUNNING_DUAL_COMET
        ),
        EdgeAnimationStyle(
            id = "cyber_crimson",
            name = "Cyber Crimson",
            subtitle = "High-voltage red & magenta laser sweep",
            isPremium = true,
            colors = listOf(Color(0xFFFF1744), Color(0xFFFF007F), Color(0xFFFF6D00), Color(0xFFFF1744)),
            motionMode = EdgeMotionMode.PULSE_CHASE
        ),
        EdgeAnimationStyle(
            id = "electric_violet",
            name = "Electric Violet",
            subtitle = "Ultraviolet & neon purple dual orbit",
            isPremium = true,
            colors = listOf(Color(0xFF7C4DFF), Color(0xFFD500F9), Color(0xFF00E5FF), Color(0xFF7C4DFF)),
            motionMode = EdgeMotionMode.ORBIT_WAVE
        ),
        EdgeAnimationStyle(
            id = "solar_gold",
            name = "Solar Gold",
            subtitle = "Liquid gold & amber plasma streak",
            isPremium = true,
            colors = listOf(Color(0xFFFFD600), Color(0xFFFF9100), Color(0xFFFFEA00), Color(0xFFFFD600)),
            motionMode = EdgeMotionMode.RUNNING_DUAL_COMET
        ),
        EdgeAnimationStyle(
            id = "matrix_emerald",
            name = "Matrix Emerald",
            subtitle = "Digital emerald & lime code pulse",
            isPremium = true,
            colors = listOf(Color(0xFF00E676), Color(0xFF1DE9B6), Color(0xFF76FF03), Color(0xFF00E676)),
            motionMode = EdgeMotionMode.PULSE_CHASE
        ),
        EdgeAnimationStyle(
            id = "plasma_magenta",
            name = "Plasma Magenta",
            subtitle = "Hot pink & neon rose plasma wave",
            isPremium = true,
            colors = listOf(Color(0xFFFF4081), Color(0xFFE040FB), Color(0xFF7C4DFF), Color(0xFFFF4081)),
            motionMode = EdgeMotionMode.ORBIT_WAVE
        ),
        EdgeAnimationStyle(
            id = "arctic_ice",
            name = "Arctic Ice",
            subtitle = "Frost white & glacier cyan shimmer",
            isPremium = true,
            colors = listOf(Color(0xFFE0F7FA), Color(0xFF18FFFF), Color(0xFF40C4FF), Color(0xFFE0F7FA)),
            motionMode = EdgeMotionMode.BREATHING_NEON
        ),
        EdgeAnimationStyle(
            id = "inferno_pulse",
            name = "Inferno Pulse",
            subtitle = "Blazing ember orange & scarlet flow",
            isPremium = true,
            colors = listOf(Color(0xFFFF3D00), Color(0xFFFF9100), Color(0xFFFFD740), Color(0xFFFF3D00)),
            motionMode = EdgeMotionMode.RUNNING_DUAL_COMET
        ),
        EdgeAnimationStyle(
            id = "galaxy_nebula",
            name = "Galaxy Nebula",
            subtitle = "Deep cosmos indigo, violet & starlight",
            isPremium = true,
            colors = listOf(Color(0xFF3D5AFE), Color(0xFFAA00FF), Color(0xFF00B0FF), Color(0xFF3D5AFE)),
            motionMode = EdgeMotionMode.ORBIT_WAVE
        ),
        EdgeAnimationStyle(
            id = "hologram_prism",
            name = "Hologram Prism",
            subtitle = "Full-spectrum iridescent rainbow loop",
            isPremium = true,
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
            isPremium = true,
            colors = listOf(Color(0xFFFFFFFF), Color(0xFF90A4AE), Color(0xFFCFD8DC), Color(0xFFFFFFFF)),
            motionMode = EdgeMotionMode.BREATHING_NEON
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
