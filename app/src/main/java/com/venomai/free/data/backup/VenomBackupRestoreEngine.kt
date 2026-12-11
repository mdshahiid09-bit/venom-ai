package com.venomai.free.data.backup

import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.TranscriptMessage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure-Kotlin Backup & Restore engine for Venom AI.
 *
 * Security & privacy contract:
 * - Exports ONLY Memories, Conversations, and Favourite Contacts.
 * - NEVER includes API keys, License state, or Owner Voice Print embeddings.
 * - Produces strict `.json` files with SHA-256 payload integrity checksum.
 * - Restore is strictly `.json`-only, merge-only (zero deletions), and idempotent.
 */
object VenomBackupRestoreEngine {

    private val canonicalJson = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val prettyJson = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun defaultBackupFileName(exportedAtMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(exportedAtMs))
        return "venom-ai-backup-$stamp.json"
    }

    fun isAllowedJsonFile(fileName: String?, mimeType: String?): Boolean {
        val cleanName = fileName?.trim().orEmpty().lowercase(Locale.ROOT)
        if (cleanName.isNotEmpty()) {
            return cleanName.endsWith(".json")
        }
        val cleanMime = mimeType?.trim().orEmpty().lowercase(Locale.ROOT)
        return cleanMime == "application/json" || cleanMime == "text/json"
    }

    fun computePayloadSha256(payload: VenomBackupPayload): String {
        val canonical = canonicalJson.encodeToString(payload)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun buildExportJson(
        memories: List<MemoryEntry>,
        conversations: List<TranscriptMessage>,
        favoriteContacts: List<FavoriteContact>,
        appVersionName: String,
        exportedAtMs: Long = System.currentTimeMillis()
    ): String {
        val payload = VenomBackupPayload(
            memories = memories,
            conversations = conversations,
            favoriteContacts = favoriteContacts
        )
        val envelope = VenomBackupEnvelope(
            app = VenomBackupEnvelope.APP_SIGNATURE,
            format = VenomBackupEnvelope.FORMAT_SIGNATURE,
            schemaVersion = VenomBackupEnvelope.CURRENT_SCHEMA_VERSION,
            appVersionName = appVersionName,
            exportedAtMs = exportedAtMs,
            excludedSensitiveData = VenomBackupEnvelope.EXCLUDED_FIELDS,
            sha256 = computePayloadSha256(payload),
            payload = payload
        )
        return prettyJson.encodeToString(envelope)
    }

    fun parseAndValidateBackupJson(
        rawJson: String,
        fileName: String,
        fileSizeBytes: Long,
        existingMemories: List<MemoryEntry>,
        existingConversations: List<TranscriptMessage>,
        existingContacts: List<FavoriteContact>
    ): BackupValidationOutcome {
        if (!isAllowedJsonFile(fileName, null)) {
            return BackupValidationOutcome.Invalid(
                title = "Only .json Files Supported",
                message = "Selected file '$fileName' is not a .json backup file. Please choose a valid Venom AI .json backup."
            )
        }
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return BackupValidationOutcome.Invalid(
                title = "Empty Backup File",
                message = "The selected .json file is empty and cannot be restored."
            )
        }
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return BackupValidationOutcome.Invalid(
                title = "Invalid JSON Structure",
                message = "The file does not contain a valid JSON object. Choose an unmodified Venom AI .json backup."
            )
        }

        val envelope = try {
            canonicalJson.decodeFromString<VenomBackupEnvelope>(trimmed)
        } catch (err: Exception) {
            return BackupValidationOutcome.Invalid(
                title = "Corrupted JSON File",
                message = "Could not parse backup JSON (${err.message?.take(120) ?: "malformed syntax"})."
            )
        }

        if (envelope.app != VenomBackupEnvelope.APP_SIGNATURE ||
            envelope.format != VenomBackupEnvelope.FORMAT_SIGNATURE
        ) {
            return BackupValidationOutcome.Invalid(
                title = "Not a Venom AI Backup",
                message = "This JSON file was not exported by Venom AI Backup & Restore."
            )
        }

        if (envelope.schemaVersion != VenomBackupEnvelope.CURRENT_SCHEMA_VERSION) {
            return BackupValidationOutcome.Invalid(
                title = "Unsupported Backup Version",
                message = "Backup schema v${envelope.schemaVersion} is not supported by this version of Venom AI."
            )
        }

        if (envelope.sha256.isBlank()) {
            return BackupValidationOutcome.Invalid(
                title = "Missing Integrity Checksum",
                message = "This backup JSON is missing its SHA-256 verification checksum."
            )
        }

        val computedHash = computePayloadSha256(envelope.payload)
        if (!computedHash.equals(envelope.sha256.trim(), ignoreCase = true)) {
            return BackupValidationOutcome.Invalid(
                title = "Backup Integrity Check Failed",
                message = "SHA-256 checksum mismatch detected. The JSON file may have been edited or corrupted during transfer."
            )
        }

        val (_, memStats) = mergeMemories(existingMemories, envelope.payload.memories)
        val (_, convStats) = mergeConversations(existingConversations, envelope.payload.conversations)
        val (_, contactStats) = mergeFavoriteContacts(existingContacts, envelope.payload.favoriteContacts)

        return BackupValidationOutcome.Valid(
            BackupPreviewSummary(
                fileName = fileName,
                fileSizeBytes = fileSizeBytes,
                exportedAtMs = envelope.exportedAtMs,
                appVersionName = envelope.appVersionName.ifBlank { "Unknown" },
                sha256Short = envelope.sha256.take(12),
                totalMemories = envelope.payload.memories.size,
                newMemories = memStats.added,
                duplicateMemories = memStats.skippedDuplicates,
                totalConversations = envelope.payload.conversations.size,
                newConversations = convStats.added,
                duplicateConversations = convStats.skippedDuplicates,
                totalContacts = envelope.payload.favoriteContacts.size,
                newContacts = contactStats.added,
                duplicateContacts = contactStats.skippedDuplicates,
                envelope = envelope
            )
        )
    }

    /**
     * Merge-only & idempotent Memories merge: never deletes existing entries.
     */
    fun mergeMemories(
        existing: List<MemoryEntry>,
        incoming: List<MemoryEntry>
    ): Pair<List<MemoryEntry>, MergeStats> {
        val result = existing.toMutableList()
        val existingIds = existing.map { it.id.trim() }.filter { it.isNotEmpty() }.toMutableSet()
        val existingTextKeys = existing.map { normalizeTextKey(it.text) }.filter { it.isNotEmpty() }.toMutableSet()

        var added = 0
        var skipped = 0
        for (item in incoming) {
            val cleanText = item.text.trim()
            if (cleanText.isEmpty()) {
                skipped++
                continue
            }
            val textKey = normalizeTextKey(cleanText)
            val idKey = item.id.trim()
            if ((idKey.isNotEmpty() && idKey in existingIds) || textKey in existingTextKeys) {
                skipped++
            } else {
                result.add(item.copy(text = cleanText))
                if (idKey.isNotEmpty()) existingIds.add(idKey)
                existingTextKeys.add(textKey)
                added++
            }
        }
        return result to MergeStats(added = added, skippedDuplicates = skipped)
    }

    /**
     * Merge-only & idempotent Conversations merge: never deletes existing transcripts.
     */
    fun mergeConversations(
        existing: List<TranscriptMessage>,
        incoming: List<TranscriptMessage>
    ): Pair<List<TranscriptMessage>, MergeStats> {
        val result = existing.toMutableList()
        val existingIds = existing.map { it.id.trim() }.filter { it.isNotEmpty() }.toMutableSet()
        val existingFingerprints = existing.map { conversationFingerprint(it) }.toMutableSet()

        var added = 0
        var skipped = 0
        for (msg in incoming) {
            val idKey = msg.id.trim()
            val fp = conversationFingerprint(msg)
            if ((idKey.isNotEmpty() && idKey in existingIds) || fp in existingFingerprints) {
                skipped++
            } else {
                result.add(msg)
                if (idKey.isNotEmpty()) existingIds.add(idKey)
                existingFingerprints.add(fp)
                added++
            }
        }
        result.sortBy { it.timestampMs }
        return result to MergeStats(added = added, skippedDuplicates = skipped)
    }

    /**
     * Merge-only & idempotent Favourite Contacts merge: never deletes existing contacts.
     */
    fun mergeFavoriteContacts(
        existing: List<FavoriteContact>,
        incoming: List<FavoriteContact>
    ): Pair<List<FavoriteContact>, MergeStats> {
        val result = existing.toMutableList()
        val existingIds = existing.map { it.id.trim() }.filter { it.isNotEmpty() }.toMutableSet()
        val existingNames = existing.map { it.name.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toMutableSet()
        val existingPhoneTails = existing.map { phoneTail(it.phoneNumber) }.filter { it.isNotEmpty() }.toMutableSet()

        var added = 0
        var skipped = 0
        for (contact in incoming) {
            val cleanName = contact.name.trim()
            val tail = phoneTail(contact.phoneNumber)
            if (cleanName.isEmpty() || tail.isEmpty()) {
                skipped++
                continue
            }
            val idKey = contact.id.trim()
            val nameKey = cleanName.lowercase(Locale.ROOT)
            if ((idKey.isNotEmpty() && idKey in existingIds) ||
                nameKey in existingNames ||
                tail in existingPhoneTails
            ) {
                skipped++
            } else {
                result.add(contact.copy(name = cleanName))
                if (idKey.isNotEmpty()) existingIds.add(idKey)
                existingNames.add(nameKey)
                existingPhoneTails.add(tail)
                added++
            }
        }
        result.sortBy { it.name.lowercase(Locale.ROOT) }
        return result to MergeStats(added = added, skippedDuplicates = skipped)
    }

    private fun normalizeTextKey(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun conversationFingerprint(msg: TranscriptMessage): String =
        "${msg.role.name}|${msg.timestampMs}|${normalizeTextKey(msg.text)}"

    private fun phoneTail(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length > 10) digits.takeLast(10) else digits
    }
}
