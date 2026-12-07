package com.venomai.free.data.model

/**
 * Official Venom AI ORB visual styles supported across Home HUD and Customization gallery.
 * Each style uses a distinct Compose Canvas renderer while preserving all live voice states.
 */
enum class OrbStyle(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val badge: String
) {
    NEON_PULSE(
        id = "neon_pulse",
        displayName = "Neon Pulse",
        subtitle = "Electric cyan-blue core with dual pulsing neon rings",
        badge = "DEFAULT"
    ),
    AURORA(
        id = "aurora",
        displayName = "Aurora",
        subtitle = "Flowing northern-lights ribbons in emerald, cyan & violet",
        badge = "FLUID"
    ),
    PLASMA(
        id = "plasma",
        displayName = "Plasma",
        subtitle = "High-energy magenta-violet plasma core with harmonic arcs",
        badge = "ENERGY"
    ),
    HOLOGRAPHIC(
        id = "holographic",
        displayName = "Holographic",
        subtitle = "Iridescent prismatic spectrum with specular glass sheen",
        badge = "PRISM"
    ),
    COSMIC(
        id = "cosmic",
        displayName = "Cosmic",
        subtitle = "Deep-space nebula sphere with orbiting stars & twin rings",
        badge = "SPACE"
    ),
    CRYSTAL(
        id = "crystal",
        displayName = "Crystal",
        subtitle = "Faceted geometric diamond core with icy cyan reflections",
        badge = "FACET"
    ),
    MINIMAL_GLOW(
        id = "minimal_glow",
        displayName = "Minimal Glow",
        subtitle = "Refined matte sphere with a calm breathing halo ring",
        badge = "CLEAN"
    ),
    ENERGY_WAVE(
        id = "energy_wave",
        displayName = "Energy Wave",
        subtitle = "Concentric acoustic sonar ripples synced to voice amplitude",
        badge = "SONAR"
    );

    companion object {
        val DEFAULT: OrbStyle = NEON_PULSE

        fun fromId(id: String?): OrbStyle {
            if (id.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: DEFAULT
        }
    }
}
