package com.venomai.free.data.backup

import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomBackupRestoreEngineTest {

    @Test
    fun exportJson_excludesSensitiveDataAndPassesSha256Validation() {
        val memories = listOf(
            MemoryEntry(id = "m1", text = "User lives in Patna", category = "Personal", createdAt = 1000L, updatedAt = 1000L)
        )
        val conversations = listOf(
            TranscriptMessage(id = "c1", role = TranscriptRole.USER, text = "Hello Venom", timestampMs = 2000L),
            TranscriptMessage(id = "c2", role = TranscriptRole.VENOM, text = "Hi there!", timestampMs = 2500L)
        )
        val contacts = listOf(
            FavoriteContact(id = "f1", name = "Mom", phoneNumber = "+919876543210", relationship = "Mother")
        )

        val json = VenomBackupRestoreEngine.buildExportJson(
            memories = memories,
            conversations = conversations,
            favoriteContacts = contacts,
            appVersionName = "1.0.165",
            exportedAtMs = 3000L
        )

        // Must never contain API keys, license keys, or voice print embeddings
        assertFalse(json.contains("apiKey", ignoreCase = true))
        assertFalse(json.contains("licenseKey", ignoreCase = true))
        assertFalse(json.contains("voiceEmbedding", ignoreCase = true))
        assertTrue(json.contains("venom_ai_backup_json"))

        val outcome = VenomBackupRestoreEngine.parseAndValidateBackupJson(
            rawJson = json,
            fileName = "venom-ai-backup-20261212-043000.json",
            fileSizeBytes = json.length.toLong(),
            existingMemories = emptyList(),
            existingConversations = emptyList(),
            existingContacts = emptyList()
        )
        assertTrue(outcome is BackupValidationOutcome.Valid)
        val preview = (outcome as BackupValidationOutcome.Valid).preview
        assertEquals(1, preview.newMemories)
        assertEquals(2, preview.newConversations)
        assertEquals(1, preview.newContacts)
    }

    @Test
    fun restoreValidation_rejectsNonJsonTamperedAndForeignFiles() {
        val nonJson = VenomBackupRestoreEngine.parseAndValidateBackupJson(
            rawJson = "{}",
            fileName = "notes.txt",
            fileSizeBytes = 2L,
            existingMemories = emptyList(),
            existingConversations = emptyList(),
            existingContacts = emptyList()
        )
        assertTrue(nonJson is BackupValidationOutcome.Invalid)

        val foreign = VenomBackupRestoreEngine.parseAndValidateBackupJson(
            rawJson = """{"app":"other_app","data":[1,2,3]}""",
            fileName = "other.json",
            fileSizeBytes = 32L,
            existingMemories = emptyList(),
            existingConversations = emptyList(),
            existingContacts = emptyList()
        )
        assertTrue(foreign is BackupValidationOutcome.Invalid)

        val validJson = VenomBackupRestoreEngine.buildExportJson(
            memories = listOf(MemoryEntry(id = "m1", text = "Original fact")),
            conversations = emptyList(),
            favoriteContacts = emptyList(),
            appVersionName = "1.0.165",
            exportedAtMs = 5000L
        )
        val tampered = validJson.replace("Original fact", "Tampered fact")
        val tamperedOutcome = VenomBackupRestoreEngine.parseAndValidateBackupJson(
            rawJson = tampered,
            fileName = "venom-ai-backup.json",
            fileSizeBytes = tampered.length.toLong(),
            existingMemories = emptyList(),
            existingConversations = emptyList(),
            existingContacts = emptyList()
        )
        assertTrue(tamperedOutcome is BackupValidationOutcome.Invalid)
        assertTrue((tamperedOutcome as BackupValidationOutcome.Invalid).title.contains("Integrity", ignoreCase = true))
    }

    @Test
    fun mergeRestore_preservesExistingDataAndIsIdempotentOnRepeatImport() {
        val existingMem = listOf(MemoryEntry(id = "local1", text = "Existing memory"))
        val incomingMem = listOf(
            MemoryEntry(id = "backup1", text = "New memory from old phone"),
            MemoryEntry(id = "dup1", text = "existing   memory")
        )
        val (merged1, stats1) = VenomBackupRestoreEngine.mergeMemories(existingMem, incomingMem)
        assertEquals(2, merged1.size)
        assertEquals(1, stats1.added)
        assertEquals(1, stats1.skippedDuplicates)

        // Importing the exact same backup a second time must add 0 duplicates
        val (merged2, stats2) = VenomBackupRestoreEngine.mergeMemories(merged1, incomingMem)
        assertEquals(2, merged2.size)
        assertEquals(0, stats2.added)
        assertEquals(2, stats2.skippedDuplicates)

        val existingContacts = listOf(FavoriteContact(id = "c1", name = "Dad", phoneNumber = "+919999988888"))
        val incomingContacts = listOf(
            FavoriteContact(id = "c2", name = "Sister", phoneNumber = "+918888877777"),
            FavoriteContact(id = "c3", name = "Father", phoneNumber = "9999988888")
        )
        val (cMerged1, cStats1) = VenomBackupRestoreEngine.mergeFavoriteContacts(existingContacts, incomingContacts)
        assertEquals(2, cMerged1.size)
        assertEquals(1, cStats1.added)
        assertEquals(1, cStats1.skippedDuplicates)

        val (cMerged2, cStats2) = VenomBackupRestoreEngine.mergeFavoriteContacts(cMerged1, incomingContacts)
        assertEquals(2, cMerged2.size)
        assertEquals(0, cStats2.added)
        assertEquals(2, cStats2.skippedDuplicates)
    }
}
