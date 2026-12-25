package com.venomai.free.data.model

import com.venomai.free.config.DeveloperIdentity
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

@Serializable
data class UserPersonalProfile(
    val name: String = "",
    val nickname: String = "",
    val gender: String = "",
    val dateOfBirth: String = "", // ISO YYYY-MM-DD (age is always calculated dynamically, never stored)
    val religion: String = "", // Optional: Muslim, Hindu, Sikh, Christian
    val occupation: String = "",
    // Kept as optional defaults ONLY for safe deserialization of legacy encrypted JSON backups.
    // Permanently removed from Personal Information UI, active counts, and AI prompt recall.
    val preferredLanguage: String = "",
    val preferredTone: String = "", // Optional: Friendly, Casual, Professional, Concise, Motivational
    val emergencyContact: String = "", // Optional: e.g. Mom - 98XXXXXXXX
    val additionalInfo: String = ""
) {
    fun hasAnyData(): Boolean =
        name.isNotBlank() ||
            nickname.isNotBlank() ||
            gender.isNotBlank() ||
            dateOfBirth.isNotBlank() ||
            religion.isNotBlank() ||
            occupation.isNotBlank() ||
            preferredTone.isNotBlank() ||
            emergencyContact.isNotBlank()

    fun savedFieldCount(): Int {
        var count = 0
        if (name.isNotBlank()) count++
        if (nickname.isNotBlank()) count++
        if (gender.isNotBlank()) count++
        if (dateOfBirth.isNotBlank()) count++
        if (religion.isNotBlank()) count++
        if (occupation.isNotBlank()) count++
        if (preferredTone.isNotBlank()) count++
        if (emergencyContact.isNotBlank()) count++
        return count
    }

    /**
     * Dynamically calculates current age in full years from dateOfBirth (YYYY-MM-DD).
     * Returns null if DOB is blank, invalid, or in the future.
     */
    fun calculateAgeYears(today: LocalDate = LocalDate.now()): Int? {
        val parsed = parseDob(dateOfBirth) ?: return null
        if (parsed.isAfter(today)) return null
        val years = Period.between(parsed, today).years
        return years.takeIf { it in 0..130 }
    }

    fun sanitized(): UserPersonalProfile {
        val cleanReligion = RELIGION_OPTIONS.firstOrNull { it.equals(religion.trim(), ignoreCase = true) } ?: ""
        val cleanGender = GENDER_OPTIONS.firstOrNull { it.equals(gender.trim(), ignoreCase = true) } ?: ""
        val cleanTone = TONE_PREF_OPTIONS.firstOrNull { it.equals(preferredTone.trim(), ignoreCase = true) } ?: ""
        val cleanDob = if (isValidDob(dateOfBirth.trim())) dateOfBirth.trim() else ""
        return UserPersonalProfile(
            name = name.trim().take(MAX_NAME_LENGTH),
            nickname = nickname.trim().take(MAX_NICKNAME_LENGTH),
            gender = cleanGender,
            dateOfBirth = cleanDob,
            religion = cleanReligion,
            occupation = occupation.trim().take(MAX_OCCUPATION_LENGTH),
            preferredLanguage = "",
            preferredTone = cleanTone,
            emergencyContact = emergencyContact.trim().take(MAX_EMERGENCY_CONTACT_LENGTH),
            additionalInfo = ""
        )
    }

    /**
     * Builds a clean, factual prompt context block containing ONLY explicitly saved active fields.
     * Legacy duplicate fields (`preferredLanguage`, `additionalInfo`) are permanently excluded.
     */
    fun toPromptContextLines(today: LocalDate = LocalDate.now()): List<String> {
        val clean = sanitized()
        val lines = mutableListOf<String>()
        if (clean.name.isNotBlank()) lines.add("- Name: ${clean.name}")
        if (clean.nickname.isNotBlank()) lines.add("- Nickname: ${clean.nickname}")
        if (clean.gender.isNotBlank()) lines.add("- Gender: ${clean.gender}")
        if (clean.dateOfBirth.isNotBlank()) {
            val age = clean.calculateAgeYears(today)
            val ageSuffix = if (age != null) " (Current calculated age: $age years)" else ""
            lines.add("- Date of Birth: ${clean.dateOfBirth}$ageSuffix")
        }
        if (clean.religion.isNotBlank()) lines.add("- Optional Religion Preference: ${clean.religion}")
        if (clean.occupation.isNotBlank()) lines.add("- Occupation: ${clean.occupation}")
        if (clean.preferredTone.isNotBlank()) lines.add("- Preferred Communication Tone: ${clean.preferredTone}")
        if (clean.emergencyContact.isNotBlank()) lines.add("- Emergency / Quick Contact: ${clean.emergencyContact}")
        return lines
    }

    companion object {
        const val TOTAL_PROFILE_FIELDS = 8
        const val MAX_NAME_LENGTH = 80
        const val MAX_NICKNAME_LENGTH = 60
        const val MAX_OCCUPATION_LENGTH = 120
        const val MAX_EMERGENCY_CONTACT_LENGTH = 100
        const val MAX_ADDITIONAL_INFO_LENGTH = 500

        val GENDER_OPTIONS = listOf("Male", "Female", "Boy", "Girl", "Other", "Non-binary", "Prefer not to say")
        val RELIGION_OPTIONS = listOf("Muslim", "Hindu", "Sikh", "Christian")
        val LANGUAGE_PREF_OPTIONS = listOf("Hinglish", "Hindi", "English", "Urdu", "Punjabi")
        val TONE_PREF_OPTIONS = listOf("Friendly", "Casual", "Professional", "Concise", "Motivational")

        private val DOB_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

        fun parseDob(raw: String?): LocalDate? {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.length != 10) return null
            return try {
                val parsed = LocalDate.parse(cleaned, DOB_FORMATTER)
                if (parsed.year < 1900) null else parsed
            } catch (_: DateTimeParseException) {
                null
            }
        }

        fun isValidDob(raw: String?, today: LocalDate = LocalDate.now()): Boolean {
            val parsed = parseDob(raw) ?: return false
            return !parsed.isAfter(today)
        }
    }
}
