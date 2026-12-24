package com.venomai.free.ui.categories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomCategoryCatalogTest {

    @Test
    fun orderedCategories_hasExactlyNineUniqueOrderedEntries() {
        val cats = VenomCategoryCatalog.orderedCategories()
        assertEquals(9, cats.size)
        assertEquals(9, cats.map { it.id }.distinct().size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9), cats.map { it.displayOrder })
        assertTrue(cats.all { it.title.isNotBlank() && it.subtitle.isNotBlank() })
    }

    @Test
    fun items_hasZeroDuplicatesAndEveryCategoryIsNonEmpty() {
        val ids = VenomCategoryCatalog.items.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        for (cat in VenomCategoryCatalog.orderedCategories()) {
            assertTrue("Category ${cat.id} should not be empty", VenomCategoryCatalog.countFor(cat) > 0)
        }
    }

    @Test
    fun classifyFutureSection_routesNewSectionsDeterministically() {
        assertEquals(VenomCategory.SECURITY_PRIVACY, VenomCategoryCatalog.classifyFutureSection("Guard Mode Anti-Theft"))
        assertEquals(VenomCategory.AUTOMATION_TRIGGERS, VenomCategoryCatalog.classifyFutureSection("Smart Jab Tab Routine"))
        assertEquals(VenomCategory.POWER_LABS_STUDIOS, VenomCategoryCatalog.classifyFutureSection("Venom Coding Lab"))
        assertEquals(VenomCategory.HISTORY_DATA_BACKUP, VenomCategoryCatalog.classifyFutureSection("Cloud Backup Export"))
        assertEquals(VenomCategory.SYSTEM_KEYS_PLANS, VenomCategoryCatalog.classifyFutureSection("Billing Plans & Update"))
        assertEquals(VenomCategory.COMMS_SOCIAL_BOTS, VenomCategoryCatalog.classifyFutureSection("Discord Social Bot"))
    }
}
