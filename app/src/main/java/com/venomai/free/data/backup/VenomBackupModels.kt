package com.venomai.free.data.backup

import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.TranscriptMessage
import kotlinx.serialization.Serializable

@Serializable
data class VenomBackupPayload(
    val memories: List<MemoryEntry> = emptyList(),
    val conversations: List<TranscriptMessage> = emptyList(),
    val favoriteContacts: List<FavoriteContact> = emptyList()
)

@Serializable
data class VenomBackupEnvelope(
    val app: String = APP_SIGNATURE,
    val format: String = FORMAT_SIGNATURE,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersionName: String = "",
    val exportedAtMs: Long = 0L,
    val excludedSensitiveData: List<String> = EXCLUDED_FIELDS,
    val sha256: String = "",
    val payload: VenomBackupPayload = VenomBackupPayload()
) {
    companion object {
        const val APP_SIGNATURE = "venom_ai"
        const val FORMAT_SIGNATURE = "venom_ai_backup_json"
        const val CURRENT_SCHEMA_VERSION = 1
        val EXCLUDED_FIELDS = listOf("api_keys", "license", "voice_print")
    }
}

data class MergeStats(
    val added: Int,
    val skippedDuplicates: Int
)

data class BackupPreviewSummary(
    val fileName: String,
    val fileSizeBytes: Long,
    val exportedAtMs: Long,
    val appVersionName: String,
    val sha256Short: String,
    val totalMemories: Int,
    val newMemories: Int,
    val duplicateMemories: Int,
    val totalConversations: Int,
    val newConversations: Int,
    val duplicateConversations: Int,
    val totalContacts: Int,
    val newContacts: Int,
    val duplicateContacts: Int,
    val envelope: VenomBackupEnvelope
) {
    val totalItems: Int get() = totalMemories + totalConversations + totalContacts
    val totalNewItems: Int get() = newMemories + newConversations + newContacts
}

enum class RestoreStage(val stepIndex: Int, val title: String) {
    VALIDATING_JSON(0, "Verifying JSON & SHA-256 Integrity"),
    MERGING_MEMORIES(1, "Merging Memories"),
    MERGING_CONVERSATIONS(2, "Merging Conversations"),
    MERGING_CONTACTS(3, "Merging Favourite Contacts"),
    COMMITTING_STATE(4, "Saving & Syncing Device State")
}

data class BackupRestoreResult(
    val fileName: String,
    val addedMemories: Int,
    val skippedMemories: Int,
    val addedConversations: Int,
    val skippedConversations: Int,
    val addedContacts: Int,
    val skippedContacts: Int
) {
    val totalAdded: Int get() = addedMemories + addedConversations + addedContacts
    val totalSkipped: Int get() = skippedMemories + skippedConversations + skippedContacts
}

sealed class BackupRestoreUiPhase {
    data object Idle : BackupRestoreUiPhase()
    data class Inspecting(val fileName: String) : BackupRestoreUiPhase()
    data class PreviewReady(
        val preview: BackupPreviewSummary,
        val includeMemories: Boolean = true,
        val includeConversations: Boolean = true,
        val includeContacts: Boolean = true
    ) : BackupRestoreUiPhase() {
        val anySelected: Boolean get() = includeMemories || includeConversations || includeContacts
    }

    data class Restoring(
        val fileName: String,
        val currentStage: RestoreStage,
        val completedStages: Set<RestoreStage>,
        val progressFraction: Float,
        val statusLine: String
    ) : BackupRestoreUiPhase()

    data class RestoreSuccess(val result: BackupRestoreResult) : BackupRestoreUiPhase()
    data class Error(val title: String, val message: String) : BackupRestoreUiPhase()
}

sealed class BackupValidationOutcome {
    data class Valid(val preview: BackupPreviewSummary) : BackupValidationOutcome()
    data class Invalid(val title: String, val message: String) : BackupValidationOutcome()
}
