package com.venomai.free.ui.designsystem

import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.ui.theme.ThemeContrastAudit
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated CI WCAG AA Contrast & Geometry Distinctness Gate across ALL 12 paid themes
 * plus Default Clay (13 total). Fails CI immediately if any theme ever introduces an
 * invisible button, low-contrast text, or unreadable icon/border.
 */
class DesignSystemContrastTest {

    @Test
    fun `all 13 design systems satisfy WCAG AA contrast ratios`() {
        val systems = VenomDesignSystems.all
        assertTrue("Expected at least 13 themes (Default + 12 Pro)", systems.size >= 13)

        val failures = mutableListOf<String>()
        for (ds in systems) {
            val c = ds.colors
            fun check(name: String, ratio: Double, min: Double) {
                if (ratio < min) {
                    failures.add("${ds.themeId}: $name = ${"%.2f".format(ratio)}:1 (min $min:1)")
                }
            }
            check("onBackground/background", ThemeContrastAudit.contrastRatio(c.onBackground, c.background), 4.5)
            check("onSurface/surface", ThemeContrastAudit.contrastRatio(c.onSurface, c.surface), 4.5)
            check("onSurface/surfaceElevated", ThemeContrastAudit.contrastRatio(c.onSurface, c.surfaceElevated), 4.5)
            check("onSurface/surfaceVariant", ThemeContrastAudit.contrastRatio(c.onSurface, c.surfaceVariant), 4.5)
            check("onPrimary/primary", ThemeContrastAudit.contrastRatio(c.onPrimary, c.primary), 4.5)
            check("onSecondary/secondary", ThemeContrastAudit.contrastRatio(c.onSecondary, c.secondary), 4.5)
            check("icon/surface", ThemeContrastAudit.contrastRatio(c.icon, c.surface), 3.0)
            check("onSurfaceMuted/surface", ThemeContrastAudit.contrastRatio(c.onSurfaceMuted, c.surface), 3.0)
            check("outlineStrong/surface", ThemeContrastAudit.contrastRatio(c.outlineStrong, c.surface), 3.0)
        }
        assertTrue("WCAG contrast failures:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    @Test
    fun `4 hero themes are unmistakably distinct in geometry nav header divider orb and typography`() {
        val clay = VenomDesignSystems.forTheme(UiDesignTheme.CLAYMORPHISM_PRO)
        val glass = VenomDesignSystems.forTheme(UiDesignTheme.LIQUID_GLASS)
        val hud = VenomDesignSystems.forTheme(UiDesignTheme.CYBERPUNK_HUD)
        val brutal = VenomDesignSystems.forTheme(UiDesignTheme.NEO_BRUTALIST)

        val heroes = listOf(clay, glass, hud, brutal)
        assertTrue(heroes.all { it.isHeroTheme })

        // Distinct SurfaceStyles, NavBarStyles, HeaderStyles, DividerStyles, OrbStyles
        assertTrue(heroes.map { it.cardStyle.surfaceStyle }.toSet().size == 4)
        assertTrue(heroes.map { it.navBarStyle }.toSet().size == 4)
        assertTrue(heroes.map { it.headerStyle }.toSet().size == 4)
        assertTrue(heroes.map { it.dividerStyle }.toSet().size == 4)
        assertTrue(heroes.map { it.orbStyle }.toSet().size == 4)

        // Authentic Cyberpunk chamfered corners (cut > 0dp, no triangles) + Monospace
        assertTrue(hud.cardStyle.cutCornerSize.value > 0f)
        assertNotEquals(clay.typography.fontToken, hud.typography.fontToken)

        // Authentic Neo-Brutalist thick border + solid hard offset shadow (4dp)
        assertTrue(brutal.cardStyle.hardOffsetShadowDp.value >= 4f)
        assertTrue(brutal.cardStyle.borderWidth.value >= 2.5f)
        assertTrue(clay.cardStyle.cornerRadius.value >= 28f)
        assertTrue(glass.cardStyle.surfaceAlpha < 0.9f)
    }
}
