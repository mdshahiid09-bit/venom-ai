package com.venomai.free.data.storage

import com.venomai.free.brain.AIContextProvider
import com.venomai.free.brain.AIIntent
import com.venomai.free.brain.IntentType
import com.venomai.free.brain.PromptMode
import com.venomai.free.brain.SystemPromptEngine
import com.venomai.free.data.model.MemoryCategories
import com.venomai.free.data.model.VenomSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MemoryStoreManualFeatureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun manualAddPersistsAcrossRestartAndSupportsSearchAndCategoryFilter() {
        val dir = tempFolder.newFolder("memories_persist")
        val store1 = MemoryStore(dir)

        val emptyOutcome = store1.add("   ", MemoryCategories.PERSONAL, isManual = true)
        assertNull(emptyOutcome.entry)
        assertTrue(store1.all().isEmpty())

        val added1 = store1.add("My Wi-Fi password is Orbit@2026", MemoryCategories.IMPORTANT, isManual = true)
        val added2 = store1.add("I prefer black coffee without sugar", MemoryCategories.PREFERENCES, isManual = true)
        val added3 = store1.add("Daily standup is at 10 AM", MemoryCategories.WORK, isManual = true)

        assertNotNull(added1.entry)
        assertTrue(added1.entry!!.isManual)
        assertNotNull(added2.entry)
        assertNotNull(added3.entry)

        // Simulate app close & restart with a fresh MemoryStore instance
        val storeAfterRestart = MemoryStore(dir)
        val loaded = storeAfterRestart.all()
        assertEquals(3, loaded.size)
        assertTrue(loaded.all { it.isManual })

        assertEquals(1, storeAfterRestart.all(MemoryCategories.IMPORTANT).size)
        assertEquals(1, storeAfterRestart.all(MemoryCategories.PREFERENCES).size)
        assertEquals(1, storeAfterRestart.all(MemoryCategories.WORK).size)

        val searchResults = storeAfterRestart.search("coffee")
        assertEquals(1, searchResults.size)
        assertEquals(MemoryCategories.PREFERENCES, searchResults.first().category)
    }

    @Test
    fun manualEditAndDeletePersistAndRemoveFromFutureAiContext() {
        val dir = tempFolder.newFolder("memories_edit_delete")
        val store = MemoryStore(dir)

        val saved = store.add("My favorite IDE is Android Studio", MemoryCategories.WORK, isManual = true).entry!!
        assertTrue(store.update(saved.id, "My favorite IDE is IntelliJ IDEA", MemoryCategories.PREFERENCES))

        val reloaded = MemoryStore(dir)
        val edited = reloaded.all().single()
        assertEquals("My favorite IDE is IntelliJ IDEA", edited.text)
        assertEquals(MemoryCategories.PREFERENCES, edited.category)
        assertTrue(edited.isManual)

        // Verify recall in both Text Chat and Gemini Live prompts + AIContextProvider
        val contextProvider = AIContextProvider(reloaded)
        val recalled = contextProvider.getRelevantMemories(
            input = "What is my favorite IDE?",
            intent = AIIntent(IntentType.MEMORY_RECALL, 0.95f),
            memoryPaused = false
        )
        assertEquals(1, recalled.size)
        assertTrue(recalled.first().text.contains("IntelliJ IDEA"))

        val promptEngine = SystemPromptEngine()
        val textPrompt = promptEngine.assemble(
            settings = VenomSettings(),
            memories = reloaded.all(),
            recentContext = emptyList(),
            mode = PromptMode.TEXT_CHAT
        )
        val livePrompt = promptEngine.assemble(
            settings = VenomSettings(),
            memories = reloaded.all(),
            recentContext = emptyList(),
            mode = PromptMode.LIVE_VOICE
        )
        assertTrue(textPrompt.contains("[Preferences | Manual] My favorite IDE is IntelliJ IDEA"))
        assertTrue(livePrompt.contains("[Preferences | Manual] My favorite IDE is IntelliJ IDEA"))

        // User deletes memory -> gone after restart & gone from future AI context
        assertTrue(reloaded.removeById(edited.id))
        val afterDelete = MemoryStore(dir)
        assertTrue(afterDelete.all().isEmpty())

        val postDeleteRecall = AIContextProvider(afterDelete).getRelevantMemories(
            input = "What is my favorite IDE?",
            intent = AIIntent(IntentType.MEMORY_RECALL, 0.95f),
            memoryPaused = false
        )
        assertTrue(postDeleteRecall.isEmpty())
    }

    @Test
    fun duplicateHandlingAndAiProtectionForManualMemories() {
        val dir = tempFolder.newFolder("memories_protection")
        val store = MemoryStore(dir)

        val manual = store.add("Allergic to peanuts", MemoryCategories.IMPORTANT, isManual = true)
        assertFalse(manual.wasDuplicateUpdated)

        // Duplicate manual add updates instead of duplicating
        val dupManual = store.add("  allergic to peanuts! ", MemoryCategories.PERSONAL, isManual = true)
        assertTrue(dupManual.wasDuplicateUpdated)
        assertEquals(1, store.all().size)
        assertEquals(MemoryCategories.PERSONAL, store.all().single().category)

        // AI remember tool cannot overwrite a manually saved memory
        val aiOverwrite = store.add("Allergic to peanuts", MemoryCategories.GENERAL, isManual = false)
        assertTrue(aiOverwrite.blockedManualOverwrite)
        assertEquals(MemoryCategories.PERSONAL, store.all().single().category)

        // AI forget tool cannot automatically delete a manually saved memory
        val aiForgetAttempt = store.remove("peanuts", includeManual = false)
        assertTrue(aiForgetAttempt.isEmpty())
        assertEquals(1, store.all().size)

        // Voice-saved memory can still be updated & forgotten by voice tools
        val voiceSave = store.add("Likes sci-fi movies", MemoryCategories.PREFERENCES, isManual = false)
        assertFalse(voiceSave.blockedManualOverwrite)
        assertEquals(2, store.all().size)

        val voiceForget = store.remove("sci-fi", includeManual = false)
        assertEquals(1, voiceForget.size)
        assertEquals(1, store.all().size)
        assertTrue(store.all().single().isManual)
    }

    @Test
    fun limitOf200MemoriesIsEnforcedWithoutSilentEviction() {
        val dir = tempFolder.newFolder("memories_limit")
        val store = MemoryStore(dir)

        for (i in 1..MemoryStore.MAX_MEMORIES) {
            val res = store.add("Permanent fact #$i", MemoryCategories.GENERAL, isManual = true)
            assertNotNull(res.entry)
            assertFalse(res.limitReached)
        }
        assertEquals(MemoryStore.MAX_MEMORIES, store.all().size)

        // 201st distinct memory must be blocked with limitReached = true and NOT delete #1
        val overflow = store.add("Permanent fact #201", MemoryCategories.IMPORTANT, isManual = true)
        assertNull(overflow.entry)
        assertTrue(overflow.limitReached)
        assertEquals(MemoryStore.MAX_MEMORIES, store.all().size)
        assertTrue(store.all().any { it.text == "Permanent fact #1" })
        assertFalse(store.all().any { it.text == "Permanent fact #201" })
    }
}
