package com.venomai.free.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogTest {

    @Test
    fun verifiedCatalogContainsOnlyOfficialVoicesWithUniqueIds() {
        val all = VoiceCatalog.allVoices
        assertEquals(30, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(16, VoiceCatalog.maleVoices().size)
        assertEquals(14, VoiceCatalog.femaleVoices().size)
    }

    @Test
    fun maleAndFemaleCategoriesHaveZeroOverlap() {
        val maleIds = VoiceCatalog.maleVoices().map { it.id }.toSet()
        val femaleIds = VoiceCatalog.femaleVoices().map { it.id }.toSet()
        assertTrue((maleIds intersect femaleIds).isEmpty())
    }

    @Test
    fun validateVoiceAcceptsVerifiedVoicesAndRejectsUnsupportedWithoutSilentFallback() {
        VoiceCatalog.allVoices.forEach { voice ->
            val res = VoiceCatalog.validateVoice(voice.id)
            assertTrue(res.isSuccess)
            assertEquals(voice.id, res.getOrThrow().id)
        }

        assertNull(VoiceCatalog.findById("FakeVoice999"))
        assertTrue(VoiceCatalog.validateVoice("FakeVoice999").isFailure)
        assertTrue(VoiceCatalog.validateVoice("").isFailure)
        assertTrue(VoiceCatalog.validateVoice(null).isFailure)
    }

    @Test
    fun girlfriendModeAllowsOnlyVerifiedFemaleVoicesAndRejectsAllMaleVoices() {
        VoiceCatalog.femaleVoices().forEach { female ->
            assertTrue(VoiceCatalog.isAllowedForGirlfriendMode(female.id))
            assertTrue(VoiceCatalog.validateGirlfriendVoice(female.id).isSuccess)
        }
        VoiceCatalog.maleVoices().forEach { male ->
            assertFalse(VoiceCatalog.isAllowedForGirlfriendMode(male.id))
            assertTrue(VoiceCatalog.validateGirlfriendVoice(male.id).isFailure)
        }
        assertFalse(VoiceCatalog.isAllowedForGirlfriendMode("UnknownVoice"))
        assertTrue(VoiceCatalog.validateGirlfriendVoice("UnknownVoice").isFailure)
    }

    @Test
    fun defaultVoicesAreValidAndCorrectlyCategorized() {
        val defaultMain = VoiceCatalog.validateVoice(VoiceCatalog.DEFAULT_VOICE_ID).getOrThrow()
        assertEquals("Fenrir", defaultMain.id)
        val defaultGf = VoiceCatalog.validateGirlfriendVoice(VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID).getOrThrow()
        assertEquals(VoiceGender.FEMALE, defaultGf.gender)
        assertEquals("Aoede", defaultGf.id)
    }
}
