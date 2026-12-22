package com.venomai.free.data.model

import com.venomai.free.brain.SystemPromptEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityLanguageStudioTest {

    @Test
    fun languageCatalogHasOver100LanguagesAndDefaultsToHinglish() {
        assertTrue(
            "Expected at least 100 languages, found ${VenomLanguageCatalog.allLanguages.size}",
            VenomLanguageCatalog.allLanguages.size >= 100
        )
        assertEquals("hinglish", VenomLanguageCatalog.DEFAULT_LANGUAGE_ID)
        val defaultLang = VenomLanguageCatalog.getOrDefault(null)
        assertEquals("hinglish", defaultLang.id)
        assertEquals("hi-IN", defaultLang.bcp47Code)

        // Check unique IDs
        val uniqueIds = VenomLanguageCatalog.allLanguages.map { it.id }.toSet()
        assertEquals(VenomLanguageCatalog.allLanguages.size, uniqueIds.size)
    }

    @Test
    fun languageCatalogResolvesIndianAndGlobalLanguages() {
        assertEquals("hinglish", VenomLanguageCatalog.findByIdOrQuery("Hinglish")?.id)
        assertEquals("hindi", VenomLanguageCatalog.findByIdOrQuery("हिन्दी")?.id)
        assertEquals("tamil", VenomLanguageCatalog.findByIdOrQuery("Tamil")?.id)
        assertEquals("spanish", VenomLanguageCatalog.findByIdOrQuery("Spanish")?.id)
        assertEquals("japanese", VenomLanguageCatalog.findByIdOrQuery("ja-JP")?.id)
        assertEquals("swahili", VenomLanguageCatalog.findByIdOrQuery("Swahili")?.id)
        assertNotNull(VenomLanguageCatalog.findByIdOrQuery("Arabic"))
    }

    @Test
    fun userGenderOptionsIncludeAllFiveRequestedValuesAndSanitizeCleanly() {
        val required = listOf("Male", "Female", "Boy", "Girl", "Other")
        required.forEach { option ->
            assertTrue("Missing $option in UserPersonalProfile.GENDER_OPTIONS", option in UserPersonalProfile.GENDER_OPTIONS)
            val profile = UserPersonalProfile(gender = option).sanitized()
            assertEquals(option, profile.gender)
        }
    }

    @Test
    fun venomGenderOptionsMapToVerifiedMaleAndFemaleVoicesAndAreFreeAcrossAllPlans() {
        assertEquals(VoiceCatalog.DEFAULT_VOICE_ID, VenomGenderOption.MALE.defaultVoiceId)
        assertEquals(VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID, VenomGenderOption.FEMALE.defaultVoiceId)
        assertEquals(VenomGenderOption.MALE, VenomGenderOption.fromId("male"))
        assertEquals(VenomGenderOption.FEMALE, VenomGenderOption.fromId("female"))

        val freeEntitlements = PlanEntitlementEngine.resolve(CustomerLicenseState())
        assertTrue(freeEntitlements.isVoiceAllowed(VenomGenderOption.MALE.defaultVoiceId))
        assertTrue(freeEntitlements.isVoiceAllowed(VenomGenderOption.FEMALE.defaultVoiceId))
    }

    @Test
    fun systemPromptEngineInjectsUserGenderVenomGenderAnd108LanguageRules() {
        val femalePrompt = SystemPromptEngine().assemble(
            settings = VenomSettings(
                venomGender = VenomGenderOption.FEMALE.id,
                preferredLanguageId = "hinglish",
                understandAllLanguages = true
            ),
            memories = emptyList(),
            recentContext = emptyList(),
            userProfile = UserPersonalProfile(gender = "Boy")
        )
        assertTrue(femalePrompt.contains("[1C. USER GENDER, VENOM GENDER & 108-LANGUAGE ENGINE]"))
        assertTrue(femalePrompt.contains("User Gender Profile: Boy"))
        assertTrue(femalePrompt.contains("Venom A.I. Gender is FEMALE"))
        assertTrue(femalePrompt.contains("main kar rahi hoon"))
        assertTrue(femalePrompt.contains("Hinglish (Default)"))
        assertTrue(femalePrompt.contains("100+ LANGUAGES AUTO-UNDERSTAND IS ENABLED"))

        val malePrompt = SystemPromptEngine().assemble(
            settings = VenomSettings(
                venomGender = VenomGenderOption.MALE.id,
                preferredLanguageId = "japanese",
                understandAllLanguages = false
            ),
            memories = emptyList(),
            recentContext = emptyList(),
            userProfile = UserPersonalProfile(gender = "Girl")
        )
        assertTrue(malePrompt.contains("User Gender Profile: Girl"))
        assertTrue(malePrompt.contains("Venom A.I. Gender is FEMALE"))
        assertTrue(malePrompt.contains("main kar rahi hoon"))
        assertTrue(malePrompt.contains("STRICT SINGLE-LANGUAGE LOCK"))
        assertTrue(malePrompt.contains("Japanese"))

        val multiLangPrompt = SystemPromptEngine().assemble(
            settings = VenomSettings(
                venomGender = VenomGenderOption.FEMALE.id,
                preferredLanguageId = "hinglish",
                allowedLanguageIds = setOf("hinglish", "en_in"),
                understandAllLanguages = false
            ),
            memories = emptyList(),
            recentContext = emptyList(),
            userProfile = UserPersonalProfile(gender = "Boy")
        )
        assertTrue(multiLangPrompt.contains("STRICT MULTI-LANGUAGE WHITELIST"))
        assertTrue(multiLangPrompt.contains("English (India)"))
        assertTrue(multiLangPrompt.contains("Hinglish"))
    }
}
