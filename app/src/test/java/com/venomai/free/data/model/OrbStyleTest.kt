package com.venomai.free.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbStyleTest {

    @Test
    fun allEightPremiumStylesExistWithUniqueIdsAndNames() {
        val entries = OrbStyle.entries
        assertEquals(30, entries.size)
        assertEquals(8, OrbStyle.freeOrbs.size)
        assertEquals(22, OrbStyle.premiumOrbs.size)
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
        assertEquals(entries.size, entries.map { it.displayName }.toSet().size)
    }

    @Test
    fun fromIdResolvesEveryStyleCaseInsensitively() {
        OrbStyle.entries.forEach { style ->
            assertEquals(style, OrbStyle.fromId(style.id))
            assertEquals(style, OrbStyle.fromId(style.id.uppercase()))
            assertEquals(style, OrbStyle.fromId("  ${style.id}  "))
        }
    }

    @Test
    fun fromIdFallsBackToDefaultOnNullBlankOrUnknownId() {
        assertEquals(OrbStyle.DEFAULT, OrbStyle.fromId(null))
        assertEquals(OrbStyle.DEFAULT, OrbStyle.fromId(""))
        assertEquals(OrbStyle.DEFAULT, OrbStyle.fromId("   "))
        assertEquals(OrbStyle.DEFAULT, OrbStyle.fromId("nonexistent_orb_style"))
    }

    @Test
    fun defaultVenomSettingsUsesDefaultOrbStyle() {
        val settings = VenomSettings()
        assertEquals(OrbStyle.DEFAULT.id, settings.orbStyleId)
        assertTrue(settings.orbStyleId.isNotBlank())
    }
}
