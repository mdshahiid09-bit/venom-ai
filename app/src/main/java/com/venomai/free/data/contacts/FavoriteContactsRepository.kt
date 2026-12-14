package com.venomai.free.data.contacts

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class FavoriteContactsRepository(private val prefs: SharedPreferences) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun getContacts(): List<FavoriteContact> {
        val raw = prefs.getString(KEY_CONTACTS, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<FavoriteContact>>(raw)
                .sortedBy { it.name.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getSettings(): FavoriteContactsSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return FavoriteContactsSettings()
        return try {
            json.decodeFromString<FavoriteContactsSettings>(raw)
        } catch (_: Exception) {
            FavoriteContactsSettings()
        }
    }

    fun saveSettings(settings: FavoriteContactsSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
    }

    fun addContact(candidate: FavoriteContact): FavoriteContactMutationResult {
        val settings = getSettings()
        val cleanName = candidate.name.trim()
        if (cleanName.isBlank()) {
            return FavoriteContactMutationResult.Failure("Contact name cannot be empty.")
        }
        val normalizedPhone = normalizePhoneNumber(candidate.phoneNumber, settings.defaultCountryCode)
            ?: return FavoriteContactMutationResult.Failure("Invalid phone number. Please enter 7 to 15 digits.")

        val rawWa = candidate.whatsappNumber.trim()
        val normalizedWa = if (rawWa.isEmpty()) {
            normalizedPhone
        } else {
            normalizePhoneNumber(rawWa, settings.defaultCountryCode)
                ?: return FavoriteContactMutationResult.Failure("Invalid WhatsApp number. Please enter 7 to 15 digits.")
        }

        val existing = getContacts()
        val phoneTail = trailingDigits(normalizedPhone)
        val duplicate = existing.firstOrNull { item ->
            item.name.equals(cleanName, ignoreCase = true) ||
                trailingDigits(item.phoneNumber) == phoneTail ||
                (candidate.nickname.isNotBlank() && item.nickname.equals(candidate.nickname.trim(), ignoreCase = true))
        }
        if (duplicate != null) {
            return FavoriteContactMutationResult.Failure(
                "Duplicate contact: '${duplicate.name}' already exists with matching name, nickname, or phone number."
            )
        }

        val now = System.currentTimeMillis()
        val saved = candidate.copy(
            name = cleanName,
            phoneNumber = normalizedPhone,
            whatsappNumber = normalizedWa,
            nickname = candidate.nickname.trim(),
            relationship = candidate.relationship.trim(),
            customLabels = candidate.customLabels.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            aiInstructions = candidate.aiInstructions.trim(),
            aiRules = candidate.aiRules.trim(),
            createdAtMs = now,
            updatedAtMs = now
        )
        persistContacts(existing + saved)
        return FavoriteContactMutationResult.Success(saved, "Added ${saved.name} to Favorite Contacts.")
    }

    fun updateContact(updated: FavoriteContact): FavoriteContactMutationResult {
        val settings = getSettings()
        val existing = getContacts()
        val index = existing.indexOfFirst { it.id == updated.id }
        if (index < 0) {
            return FavoriteContactMutationResult.Failure("Contact not found.")
        }
        val cleanName = updated.name.trim()
        if (cleanName.isBlank()) {
            return FavoriteContactMutationResult.Failure("Contact name cannot be empty.")
        }
        val normalizedPhone = normalizePhoneNumber(updated.phoneNumber, settings.defaultCountryCode)
            ?: return FavoriteContactMutationResult.Failure("Invalid phone number. Please enter 7 to 15 digits.")

        val rawWa = updated.whatsappNumber.trim()
        val normalizedWa = if (rawWa.isEmpty()) {
            normalizedPhone
        } else {
            normalizePhoneNumber(rawWa, settings.defaultCountryCode)
                ?: return FavoriteContactMutationResult.Failure("Invalid WhatsApp number. Please enter 7 to 15 digits.")
        }

        val phoneTail = trailingDigits(normalizedPhone)
        val conflict = existing.firstOrNull { item ->
            item.id != updated.id && (
                item.name.equals(cleanName, ignoreCase = true) ||
                    trailingDigits(item.phoneNumber) == phoneTail
                )
        }
        if (conflict != null) {
            return FavoriteContactMutationResult.Failure(
                "Another favorite contact '${conflict.name}' already uses that name or phone number."
            )
        }

        val saved = updated.copy(
            name = cleanName,
            phoneNumber = normalizedPhone,
            whatsappNumber = normalizedWa,
            nickname = updated.nickname.trim(),
            relationship = updated.relationship.trim(),
            customLabels = updated.customLabels.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            aiInstructions = updated.aiInstructions.trim(),
            aiRules = updated.aiRules.trim(),
            updatedAtMs = System.currentTimeMillis()
        )
        val next = existing.toMutableList()
        next[index] = saved
        persistContacts(next)
        return FavoriteContactMutationResult.Success(saved, "Updated ${saved.name}.")
    }

    fun deleteContact(contactId: String): Boolean {
        val existing = getContacts()
        val filtered = existing.filterNot { it.id == contactId }
        if (filtered.size == existing.size) return false
        persistContacts(filtered)
        return true
    }

    /**
     * Resolves Favorite Contacts by name, nickname, relationship, or custom label.
     * Exact matches take priority over partial matches so ambiguous queries return multiple matches.
     */
    fun findMatchingContacts(query: String): List<FavoriteContact> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val contacts = getContacts()

        val exact = contacts.filter { c ->
            c.name.equals(q, ignoreCase = true) ||
                c.nickname.equals(q, ignoreCase = true) ||
                c.relationship.equals(q, ignoreCase = true) ||
                c.customLabels.any { it.equals(q, ignoreCase = true) }
        }
        if (exact.isNotEmpty()) return exact

        return contacts.filter { c ->
            c.name.lowercase().contains(q) ||
                c.nickname.lowercase().contains(q) ||
                c.relationship.lowercase().contains(q) ||
                c.customLabels.any { it.lowercase().contains(q) }
        }
    }

    fun buildAiContextSummary(): String {
        val settings = getSettings()
        if (!settings.moduleEnabled || !settings.aiAutoContextEnabled) return ""
        val contacts = getContacts()
        if (contacts.isEmpty()) return ""
        return buildString {
            appendLine("FAVORITE CONTACTS CONTEXT (${contacts.size} saved):")
            contacts.forEach { c ->
                val parts = mutableListOf(c.name)
                if (c.nickname.isNotBlank()) parts.add("nickname='${c.nickname}'")
                if (c.relationship.isNotBlank()) parts.add("relation='${c.relationship}'")
                if (c.customLabels.isNotEmpty()) parts.add("labels=${c.customLabels.joinToString("/")}")
                if (c.preferWhatsApp) parts.add("preferWhatsApp=true")
                if (c.aiInstructions.isNotBlank()) parts.add("instructions='${c.aiInstructions}'")
                if (c.aiRules.isNotBlank()) parts.add("rules='${c.aiRules}'")
                appendLine("- ${parts.joinToString(" | ")}")
            }
        }.trim()
    }

    fun replaceAllContactsSafely(contacts: List<FavoriteContact>) {
        persistContacts(contacts)
    }

    private fun persistContacts(contacts: List<FavoriteContact>) {
        prefs.edit().putString(KEY_CONTACTS, json.encodeToString(contacts)).apply()
    }

    companion object {
        private const val PREFS_NAME = "venom_favorite_contacts_prefs"
        private const val KEY_CONTACTS = "favorite_contacts_json"
        private const val KEY_SETTINGS = "favorite_contacts_settings_json"

        fun create(context: Context): FavoriteContactsRepository {
            val appCtx = context.applicationContext
            fun buildEnc(): SharedPreferences {
                val masterKey = MasterKey.Builder(appCtx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                return EncryptedSharedPreferences.create(
                    appCtx,
                    PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }
            val prefs = try {
                buildEnc()
            } catch (_: Throwable) {
                runCatching { appCtx.deleteSharedPreferences(PREFS_NAME) }
                try {
                    buildEnc()
                } catch (_: Throwable) {
                    appCtx.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
                }
            }
            return FavoriteContactsRepository(prefs)
        }

        fun normalizePhoneNumber(raw: String, defaultCountryCode: String = "+91"): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val hasPlus = trimmed.startsWith("+")
            val digits = trimmed.filter { it.isDigit() }
            if (digits.length !in 7..15) return null
            return if (hasPlus) {
                "+$digits"
            } else if (digits.length == 10 && defaultCountryCode.startsWith("+")) {
                "$defaultCountryCode$digits"
            } else {
                digits
            }
        }

        fun trailingDigits(phone: String): String {
            val d = phone.filter { it.isDigit() }
            return if (d.length >= 10) d.takeLast(10) else d
        }
    }
}
