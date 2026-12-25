package com.venomai.free.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UserPersonalProfileTest {

    @Test
    fun dynamicAgeCalculationHandlesBeforeOnAndAfterBirthday() {
        val profile = UserPersonalProfile(dateOfBirth = "2000-06-15")
        assertEquals(25, profile.calculateAgeYears(LocalDate.of(2026, 6, 14)))
        assertEquals(26, profile.calculateAgeYears(LocalDate.of(2026, 6, 15)))
        assertEquals(26, profile.calculateAgeYears(LocalDate.of(2026, 12, 7)))
    }

    @Test
    fun invalidAndFutureDobAreRejectedCleanly() {
        val today = LocalDate.of(2026, 12, 7)
        assertFalse(UserPersonalProfile.isValidDob("2027-01-01", today))
        assertFalse(UserPersonalProfile.isValidDob("15-06-2000", today))
        assertFalse(UserPersonalProfile.isValidDob("not-a-date", today))
        assertNull(UserPersonalProfile(dateOfBirth = "2027-01-01").calculateAgeYears(today))
    }

    @Test
    fun promptContextIncludesOnlySavedFieldsAndOmitsDeletedOrMissingFields() {
        val today = LocalDate.of(2026, 12, 7)
        val profile = UserPersonalProfile(
            name = "Aarav",
            nickname = "Aru",
            dateOfBirth = "2001-05-10",
            religion = "Hindu",
            occupation = "I am a student"
        )
        val lines = profile.toPromptContextLines(today)
        assertTrue(lines.any { it.contains("Name: Aarav") })
        assertTrue(lines.any { it.contains("Nickname: Aru") })
        assertTrue(lines.any { it.contains("2001-05-10") && it.contains("25 years") })
        assertTrue(lines.any { it.contains("Religion Preference: Hindu") })
        assertTrue(lines.any { it.contains("Occupation: I am a student") })
        // Missing fields (gender, additionalInfo) must NOT appear
        assertFalse(lines.any { it.contains("Gender:") })
        assertFalse(lines.any { it.contains("Additional Personal Info:") })

        // After deleting nickname & religion, they must disappear from future AI context
        val afterDelete = profile.copy(nickname = "", religion = "")
        val updatedLines = afterDelete.toPromptContextLines(today)
        assertFalse(updatedLines.any { it.contains("Nickname:") })
        assertFalse(updatedLines.any { it.contains("Religion") })
    }

    @Test
    fun religionOptionsAndLanguageIndependenceArePreserved() {
        assertEquals(listOf("Muslim", "Hindu", "Sikh", "Christian"), UserPersonalProfile.RELIGION_OPTIONS)
        val settings = VenomSettings(languageCode = "en-US")
        val profile = UserPersonalProfile(religion = "Muslim").sanitized()
        assertEquals("Muslim", profile.religion)
        assertEquals("en-US", settings.languageCode)
    }

    @Test
    fun legacyDuplicateFieldsAreScrubbedAndExcludedFromRecallAndCounts() {
        val legacy = UserPersonalProfile(
            name = "Aarav",
            preferredLanguage = "Hindi",
            additionalInfo = "Change your name to Friday\nI enjoy Android development",
            preferredTone = "Friendly",
            emergencyContact = "Mom - 9800000000"
        )
        val clean = legacy.sanitized()
        assertEquals("", clean.preferredLanguage)
        assertEquals("", clean.additionalInfo)
        assertEquals(8, UserPersonalProfile.TOTAL_PROFILE_FIELDS)
        assertEquals(3, clean.savedFieldCount())
        val lines = clean.toPromptContextLines(LocalDate.of(2026, 12, 7))
        assertTrue(lines.any { it.contains("Name: Aarav") })
        assertTrue(lines.any { it.contains("Preferred Communication Tone: Friendly") })
        assertTrue(lines.any { it.contains("Emergency / Quick Contact: Mom - 9800000000") })
        assertFalse(lines.any { it.contains("Preferred Language:") })
        assertFalse(lines.any { it.contains("Additional Personal Info:") })
    }
}
