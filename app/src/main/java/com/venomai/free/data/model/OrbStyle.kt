package com.venomai.free.data.model

/**
 * Official Venom AI ORB visual styles supported across Home HUD and Customization gallery.
 * - 8 Free Orbs (available on all plans)
 * - 22 Paid-Only Next-Gen Orbs (AGSL RuntimeShader on Android 13+ / smooth 60fps Canvas fallback)
 */
enum class OrbStyle(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val badge: String,
    val isPremium: Boolean = false
) {
    // --- 8 FREE ORBS (ALL PLANS) ---
    NEON_PULSE(
        id = "neon_pulse",
        displayName = "Neon Pulse",
        subtitle = "Electric cyan-blue core with dual pulsing neon rings",
        badge = "DEFAULT",
        isPremium = false
    ),
    AURORA(
        id = "aurora",
        displayName = "Aurora",
        subtitle = "Flowing northern-lights ribbons in emerald, cyan & violet",
        badge = "FLUID",
        isPremium = false
    ),
    PLASMA(
        id = "plasma",
        displayName = "Plasma",
        subtitle = "High-energy magenta-violet plasma core with harmonic arcs",
        badge = "ENERGY",
        isPremium = false
    ),
    HOLOGRAPHIC(
        id = "holographic",
        displayName = "Holographic",
        subtitle = "Iridescent prismatic spectrum with specular glass sheen",
        badge = "PRISM",
        isPremium = false
    ),
    COSMIC(
        id = "cosmic",
        displayName = "Cosmic",
        subtitle = "Deep-space nebula sphere with orbiting stars & twin rings",
        badge = "SPACE",
        isPremium = false
    ),
    CRYSTAL(
        id = "crystal",
        displayName = "Crystal",
        subtitle = "Faceted geometric diamond core with icy cyan reflections",
        badge = "FACET",
        isPremium = false
    ),
    MINIMAL_GLOW(
        id = "minimal_glow",
        displayName = "Minimal Flow",
        subtitle = "Refined matte sphere with a calm breathing halo ring",
        badge = "CLEAN",
        isPremium = false
    ),
    ENERGY_WAVE(
        id = "energy_wave",
        displayName = "Energy Wave",
        subtitle = "Concentric acoustic sonar ripples synced to voice amplitude",
        badge = "SONAR",
        isPremium = false
    ),

    // --- 22 PAID-ONLY NEXT-GEN ORBS (PRO / MAX) ---
    QUANTUM_SINGULARITY(
        id = "quantum_singularity",
        displayName = "Quantum Singularity",
        subtitle = "Gravitational event horizon with relativistic lensing disk",
        badge = "PRO",
        isPremium = true
    ),
    CYBERNETIC_TESSERACT(
        id = "cybernetic_tesseract",
        displayName = "Cybernetic Tesseract",
        subtitle = "Counter-rotating 4D neon hypercube inside an energy core",
        badge = "PRO",
        isPremium = true
    ),
    SOLAR_FLARE_CORONA(
        id = "solar_flare_corona",
        displayName = "Solar Flare Corona",
        subtitle = "Blazing stellar plasma sphere with reactive solar prominences",
        badge = "PRO",
        isPremium = true
    ),
    BIOLUMINESCENT_JELLY(
        id = "bioluminescent_jelly",
        displayName = "Bioluminescent Jelly",
        subtitle = "Deep-ocean teal glow with pulsing bioluminescent tendrils",
        badge = "PRO",
        isPremium = true
    ),
    HYPERDRIVE_WARP(
        id = "hyperdrive_warp",
        displayName = "Hyperdrive Warp",
        subtitle = "Starfield warp streaks accelerating with every spoken word",
        badge = "PRO",
        isPremium = true
    ),
    LIQUID_MERCURY(
        id = "liquid_mercury",
        displayName = "Liquid Mercury",
        subtitle = "Morphing chrome droplet with specular metallic sheen",
        badge = "PRO",
        isPremium = true
    ),
    ARCANE_RUNIC_CIRCLE(
        id = "arcane_runic_circle",
        displayName = "Arcane Runic Circle",
        subtitle = "Rotating golden geometric sigils over a violet arcane core",
        badge = "PRO",
        isPremium = true
    ),
    PRISM_REFRACTION(
        id = "prism_refraction",
        displayName = "Prism Refraction",
        subtitle = "Full-spectrum refractive dispersion halo with glass highlights",
        badge = "PRO",
        isPremium = true
    ),
    LIGHTNING_STORM_CORE(
        id = "lightning_storm_core",
        displayName = "Lightning Storm Core",
        subtitle = "High-voltage electric arcs surging from a thundercloud core",
        badge = "PRO",
        isPremium = true
    ),
    SAKURA_VORTEX(
        id = "sakura_vortex",
        displayName = "Sakura Vortex",
        subtitle = "Swirling cherry blossom petals around a rose-quartz sphere",
        badge = "PRO",
        isPremium = true
    ),
    OBSIDIAN_MAGMA(
        id = "obsidian_magma",
        displayName = "Obsidian Magma",
        subtitle = "Dark volcanic crust glowing with molten lava fissures",
        badge = "PRO",
        isPremium = true
    ),
    NEBULA_SUPERNOVA(
        id = "nebula_supernova",
        displayName = "Nebula Supernova",
        subtitle = "Explosive cosmic shockwave in magenta, cyan & starlight",
        badge = "PRO",
        isPremium = true
    ),
    NEURAL_SYNAPSE(
        id = "neural_synapse",
        displayName = "Neural Synapse",
        subtitle = "Interconnected AI synaptic nodes pulsing in real time",
        badge = "PRO",
        isPremium = true
    ),
    MATRIX_DIGITAL_RAIN(
        id = "matrix_digital_rain",
        displayName = "Matrix Digital Rain",
        subtitle = "Cascading emerald cyber-streams inside a glowing matrix orb",
        badge = "PRO",
        isPremium = true
    ),
    ARCTIC_DIAMOND(
        id = "arctic_diamond",
        displayName = "Arctic Diamond",
        subtitle = "Crystalline glacial hexagon with crisp polar refractions",
        badge = "PRO",
        isPremium = true
    ),
    PHOENIX_REBIRTH(
        id = "phoenix_rebirth",
        displayName = "Phoenix Rebirth",
        subtitle = "Radiant amber-crimson flames with twin rising fire arcs",
        badge = "PRO",
        isPremium = true
    ),
    SONAR_ABYSS(
        id = "sonar_abyss",
        displayName = "Sonar Abyss",
        subtitle = "Expanding deep-sea acoustic rings in electric cyan",
        badge = "PRO",
        isPremium = true
    ),
    SYNTHWAVE_SUN(
        id = "synthwave_sun",
        displayName = "Synthwave Sun",
        subtitle = "Retro 1980s neon sunset stripes framed by a laser horizon",
        badge = "PRO",
        isPremium = true
    ),
    AUDIO_SPECTRUM_CROWN(
        id = "audio_spectrum_crown",
        displayName = "Audio Spectrum Crown",
        subtitle = "24-bar radial voice equalizer reactive to live audio",
        badge = "PRO",
        isPremium = true
    ),
    VOID_ECLIPSE(
        id = "void_eclipse",
        displayName = "Void Eclipse",
        subtitle = "Pitch-black eclipse core encircled by a blazing golden corona",
        badge = "PRO",
        isPremium = true
    ),
    CELESTIAL_ASTROLABE(
        id = "celestial_astrolabe",
        displayName = "Celestial Astrolabe",
        subtitle = "Interlocking golden astronomical rings in deep midnight blue",
        badge = "PRO",
        isPremium = true
    ),
    DNA_HELIX_CORE(
        id = "dna_helix_core",
        displayName = "DNA Helix Core",
        subtitle = "Twisting emerald-blue double helix synced to speech energy",
        badge = "PRO",
        isPremium = true
    );

    companion object {
        val DEFAULT: OrbStyle = NEON_PULSE
        val freeOrbs: List<OrbStyle> = entries.filterNot { it.isPremium }
        val premiumOrbs: List<OrbStyle> = entries.filter { it.isPremium }

        fun fromId(id: String?): OrbStyle {
            if (id.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: DEFAULT
        }
    }
}
