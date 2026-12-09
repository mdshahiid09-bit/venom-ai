package com.venomai.free.data.contacts

import android.content.SharedPreferences
import com.venomai.free.brain.AIToolOrchestrator
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteContactsRepositoryTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val map = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                if (clearAll) map.clear()
                pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
                return true
            }
            override fun apply() { commit() }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test
    fun addUpdateDeleteAndPersistAcrossReload() {
        val prefs = InMemorySharedPreferences()
        val repo1 = FavoriteContactsRepository(prefs)

        val addRes = repo1.addContact(
            FavoriteContact(
                name = "Sunita Sharma",
                phoneNumber = "9876543210",
                relationship = "Mother",
                nickname = "Mummy",
                customLabels = listOf("Family", "VIP"),
                aiInstructions = "Speak politely in Hindi",
                aiRules = "Always confirm before calling"
            )
        )
        assertTrue(addRes is FavoriteContactMutationResult.Success)
        val saved = (addRes as FavoriteContactMutationResult.Success).contact
        assertEquals("+919876543210", saved.phoneNumber)

        // New repo instance simulates app restart
        val repo2 = FavoriteContactsRepository(prefs)
        val matchesByNick = repo2.findMatchingContacts("Mummy")
        assertEquals(1, matchesByNick.size)
        assertEquals("Sunita Sharma", matchesByNick.first().name)
        assertTrue(repo2.buildAiContextSummary().contains("Always confirm before calling"))

        // Update
        val updateRes = repo2.updateContact(saved.copy(nickname = "Maa"))
        assertTrue(updateRes is FavoriteContactMutationResult.Success)
        assertEquals("Maa", repo2.findMatchingContacts("Maa").first().nickname)

        // Delete
        assertTrue(repo2.deleteContact(saved.id))
        assertTrue(repo2.getContacts().isEmpty())
    }

    @Test
    fun rejectsInvalidNumbersAndDuplicates() {
        val repo = FavoriteContactsRepository(InMemorySharedPreferences())
        val invalid = repo.addContact(FavoriteContact(name = "Test", phoneNumber = "123"))
        assertTrue(invalid is FavoriteContactMutationResult.Failure)

        val first = repo.addContact(FavoriteContact(name = "Rahul Verma", phoneNumber = "9811112222", nickname = "Bestie"))
        assertTrue(first is FavoriteContactMutationResult.Success)

        val dupPhone = repo.addContact(FavoriteContact(name = "Other Name", phoneNumber = "+91 9811112222"))
        assertTrue(dupPhone is FavoriteContactMutationResult.Failure)

        val dupNick = repo.addContact(FavoriteContact(name = "Other Name 2", phoneNumber = "9899998888", nickname = "bestie"))
        assertTrue(dupNick is FavoriteContactMutationResult.Failure)
    }

    @Test
    fun ambiguousMatchesReturnMultipleForClarification() {
        val repo = FavoriteContactsRepository(InMemorySharedPreferences())
        repo.addContact(FavoriteContact(name = "Rahul Verma", phoneNumber = "9811112222"))
        repo.addContact(FavoriteContact(name = "Rahul Singh", phoneNumber = "9833334444"))

        val matches = repo.findMatchingContacts("Rahul")
        assertEquals(2, matches.size)
    }

    @Test
    fun settingsDisableAiContextSummary() {
        val repo = FavoriteContactsRepository(InMemorySharedPreferences())
        repo.addContact(FavoriteContact(name = "Aman", phoneNumber = "9877776666", aiRules = "Rule 1"))
        assertTrue(repo.buildAiContextSummary().contains("Rule 1"))

        repo.saveSettings(FavoriteContactsSettings(moduleEnabled = false))
        assertEquals("", repo.buildAiContextSummary())
    }

    @Test
    fun orchestratorValidatesManageFavoriteContactsArgs() {
        assertNull(
            AIToolOrchestrator.validateToolArgs(
                "manage_favorite_contacts",
                buildJsonObject { put("action", "list") }
            )
        )
        assertNotNull(
            AIToolOrchestrator.validateToolArgs(
                "manage_favorite_contacts",
                buildJsonObject {
                    put("action", "add")
                    put("name", "Mummy")
                }
            )
        )
        assertNull(
            AIToolOrchestrator.validateToolArgs(
                "manage_favorite_contacts",
                buildJsonObject {
                    put("action", "add")
                    put("name", "Mummy")
                    put("phone", "9876543210")
                }
            )
        )
    }
}
