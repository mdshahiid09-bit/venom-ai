package com.venomai.free.buildstudio.backup

import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProject
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.VenomSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class BackupSection(val label: String) {
    SETTINGS_CUSTOMIZATION("Settings & Customization"),
    MEMORIES("Smart Memories"),
    TRANSCRIPTS("Transcripts"),
    AI_PROVIDERS("AI Provider Configs (Keyless)"),
    WEBSITE_PROJECTS("Website Projects & History"),
    ANDROID_PROJECTS("Android Projects & History")
}

enum class BackupScheduleFrequency(val id: String, val label: String, val intervalMs: Long) {
    OFF("off", "Manual Only", 0L),
    DAILY("daily", "Daily", 24L * 60L * 60L * 1000L),
    WEEKLY("weekly", "Weekly", 7L * 24L * 60L * 60L * 1000L);

    companion object {
        fun fromId(raw: String?): BackupScheduleFrequency =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() } ?: OFF
    }
}

@Serializable
data class BackupSafeSettingsSnapshot(
    val modelId: String = "gemini-3.8-live",
    val voiceName: String = "Fenrir",
    val languageCode: String = "hi-IN",
    val systemInstruction: String = VenomSettings.DEFAULT_SYSTEM_INSTRUCTION,
    val bargeInEnabled: Boolean = true,
    val loudspeakerEnabled: Boolean = true,
    val vadSilenceMs: Int = 220,
    val highSpeechSensitivity: Boolean = true,
    val micGainBoostEnabled: Boolean = true,
    val memoryPaused: Boolean = false,
    val voicePersonality: String = "Professional Jarvis",
    val orbStyleId: String = OrbStyle.DEFAULT.id,
    val girlfriendVoiceName: String = "Aoede",
    val buildStudioThemeId: String = "system",
    val customInstructions: GlobalCustomInstructionsConfig = GlobalCustomInstructionsConfig(),
    val girlfriendMode: GirlfriendModeConfig = GirlfriendModeConfig.defaultConfig()
)

@Serializable
data class BackupProjectBundle(
    val project: BuildStudioProject,
    val files: Map<String, String> = emptyMap()
)

@Serializable
data class EncryptedBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtMs: Long = 0L,
    val safeSettings: BackupSafeSettingsSnapshot? = null,
    val memories: List<MemoryEntry> = emptyList(),
    val transcripts: List<TranscriptMessage> = emptyList(),
    val aiProvidersConfig: BuildStudioAiConfigStorage? = null,
    val websiteProjects: List<BackupProjectBundle> = emptyList(),
    val androidProjects: List<BackupProjectBundle> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

@Serializable
data class BackupArchiveManifest(
    val format: String = "VENOM_ENCRYPTED_BACKUP",
    val schemaVersion: Int = EncryptedBackupPayload.CURRENT_SCHEMA_VERSION,
    val appVersionName: String = "1.0.88",
    val createdAtMs: Long = 0L,
    val sections: List<BackupSection> = emptyList(),
    val encrypted: Boolean = true,
    val saltBase64: String = "",
    val ivBase64: String = "",
    val payloadSha256: String = "",
    val itemCountsSummary: Map<String, Int> = emptyMap()
)

@Serializable
data class BackupHistoryEntry(
    val id: String,
    val fileName: String,
    val createdAtMs: Long,
    val sizeBytes: Long,
    val sections: List<BackupSection>,
    val isScheduled: Boolean = false,
    val sha256: String = ""
)

data class BackupCreateResult(
    val success: Boolean,
    val fileName: String = "",
    val archiveBytes: ByteArray = ByteArray(0),
    val manifest: BackupArchiveManifest? = null,
    val historyEntry: BackupHistoryEntry? = null,
    val errorMessage: String? = null
)

data class RestorePreviewResult(
    val isValid: Boolean,
    val manifest: BackupArchiveManifest? = null,
    val payload: EncryptedBackupPayload? = null,
    val errorMessage: String? = null
)

data class RestoreExecuteResult(
    val success: Boolean,
    val restoredSections: List<BackupSection> = emptyList(),
    val rolledBack: Boolean = false,
    val message: String
)

class BuildStudioBackupManager(
    private val backupDir: File
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        if (!backupDir.exists()) backupDir.mkdirs()
    }

    fun listBackupHistory(): List<BackupHistoryEntry> {
        val histFile = File(backupDir, "backup_history.json")
        if (!histFile.exists()) return emptyList()
        return try {
            val raw = histFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString<List<BackupHistoryEntry>>(raw)
                .sortedByDescending { it.createdAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getBackupArchiveBytes(fileName: String): ByteArray? {
        val f = File(backupDir, fileName.replace("..", ""))
        return if (f.exists() && f.isFile) f.readBytes() else null
    }

    fun deleteBackupHistoryEntry(id: String): Boolean {
        val list = listBackupHistory()
        val target = list.firstOrNull { it.id == id } ?: return false
        File(backupDir, target.fileName).delete()
        saveBackupHistory(list.filterNot { it.id == id })
        return true
    }

    /**
     * Builds an AES-256-GCM encrypted ZIP backup container.
     * NEVER exports API keys, license keys, or custom secret headers unencrypted.
     */
    fun createEncryptedBackup(
        password: String,
        sections: Set<BackupSection>,
        appVersionName: String,
        settings: VenomSettings,
        customInstructions: GlobalCustomInstructionsConfig,
        girlfriendMode: GirlfriendModeConfig,
        memories: List<MemoryEntry>,
        transcripts: List<TranscriptMessage>,
        aiConfig: BuildStudioAiConfigStorage,
        projectRepository: BuildStudioProjectRepository,
        isScheduled: Boolean = false
    ): BackupCreateResult {
        if (password.length < 4) {
            return BackupCreateResult(false, errorMessage = "Backup password must be at least 4 characters.")
        }
        if (sections.isEmpty()) {
            return BackupCreateResult(false, errorMessage = "Select at least one backup section.")
        }

        val now = System.currentTimeMillis()
        val allProjects = projectRepository.listProjects()
        val webBundles = if (BackupSection.WEBSITE_PROJECTS in sections) {
            allProjects.filter { it.type == BuildProjectType.WEBSITE }.map { p ->
                BackupProjectBundle(p, projectRepository.getProjectFiles(p.id))
            }
        } else {
            emptyList()
        }
        val androidBundles = if (BackupSection.ANDROID_PROJECTS in sections) {
            allProjects.filter { it.type == BuildProjectType.ANDROID_APP }.map { p ->
                BackupProjectBundle(p, projectRepository.getProjectFiles(p.id))
            }
        } else {
            emptyList()
        }

        val safeSettings = if (BackupSection.SETTINGS_CUSTOMIZATION in sections) {
            BackupSafeSettingsSnapshot(
                modelId = settings.modelId,
                voiceName = settings.voiceName,
                languageCode = settings.languageCode,
                systemInstruction = settings.systemInstruction,
                bargeInEnabled = settings.bargeInEnabled,
                loudspeakerEnabled = settings.loudspeakerEnabled,
                vadSilenceMs = settings.vadSilenceMs,
                highSpeechSensitivity = settings.highSpeechSensitivity,
                micGainBoostEnabled = settings.micGainBoostEnabled,
                memoryPaused = settings.memoryPaused,
                voicePersonality = settings.voicePersonality,
                orbStyleId = settings.orbStyleId,
                girlfriendVoiceName = settings.girlfriendVoiceName,
                buildStudioThemeId = settings.buildStudioThemeMode.id,
                customInstructions = customInstructions,
                girlfriendMode = girlfriendMode
            )
        } else {
            null
        }

        val payload = EncryptedBackupPayload(
            schemaVersion = EncryptedBackupPayload.CURRENT_SCHEMA_VERSION,
            createdAtMs = now,
            safeSettings = safeSettings,
            memories = if (BackupSection.MEMORIES in sections) memories else emptyList(),
            transcripts = if (BackupSection.TRANSCRIPTS in sections) transcripts else emptyList(),
            aiProvidersConfig = if (BackupSection.AI_PROVIDERS in sections) aiConfig.normalized() else null,
            websiteProjects = webBundles,
            androidProjects = androidBundles
        )

        val plainBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val encryptedBytes = encryptAesGcm(plainBytes, password, salt, iv)

        val counts = buildMap {
            if (BackupSection.MEMORIES in sections) put("memories", payload.memories.size)
            if (BackupSection.TRANSCRIPTS in sections) put("transcripts", payload.transcripts.size)
            if (BackupSection.WEBSITE_PROJECTS in sections) put("websites", webBundles.size)
            if (BackupSection.ANDROID_PROJECTS in sections) put("androidProjects", androidBundles.size)
        }

        val manifest = BackupArchiveManifest(
            schemaVersion = EncryptedBackupPayload.CURRENT_SCHEMA_VERSION,
            appVersionName = appVersionName,
            createdAtMs = now,
            sections = sections.toList(),
            encrypted = true,
            saltBase64 = java.util.Base64.getEncoder().encodeToString(salt),
            ivBase64 = java.util.Base64.getEncoder().encodeToString(iv),
            payloadSha256 = BuildStudioProjectRepository.sha256Hex(encryptedBytes),
            itemCountsSummary = counts
        )

        val zipBaos = ByteArrayOutputStream()
        ZipOutputStream(zipBaos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("payload.enc"))
            zos.write(encryptedBytes)
            zos.closeEntry()
        }
        val archiveBytes = zipBaos.toByteArray()
        val fileName = "venom-backup-$now.zip"
        File(backupDir, fileName).writeBytes(archiveBytes)

        val historyEntry = BackupHistoryEntry(
            id = UUID.randomUUID().toString(),
            fileName = fileName,
            createdAtMs = now,
            sizeBytes = archiveBytes.size.toLong(),
            sections = sections.toList(),
            isScheduled = isScheduled,
            sha256 = BuildStudioProjectRepository.sha256Hex(archiveBytes)
        )
        val nextHistory = (listOf(historyEntry) + listBackupHistory()).take(20)
        saveBackupHistory(nextHistory)

        return BackupCreateResult(
            success = true,
            fileName = fileName,
            archiveBytes = archiveBytes,
            manifest = manifest,
            historyEntry = historyEntry
        )
    }

    /**
     * Reads, validates checksum & schema compatibility, decrypts with password,
     * and returns a Restore Preview without modifying any app data.
     */
    fun inspectAndDecryptBackup(
        archiveBytes: ByteArray,
        password: String
    ): RestorePreviewResult {
        if (archiveBytes.isEmpty()) {
            return RestorePreviewResult(false, errorMessage = "Backup archive is empty or corrupt.")
        }
        var manifestBytes: ByteArray? = null
        var encryptedPayloadBytes: ByteArray? = null

        try {
            ZipInputStream(ByteArrayInputStream(archiveBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    when (entry.name) {
                        "manifest.json" -> manifestBytes = zis.readBytes()
                        "payload.enc" -> encryptedPayloadBytes = zis.readBytes()
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: Exception) {
            return RestorePreviewResult(false, errorMessage = "Corrupt backup ZIP: ${e.localizedMessage}")
        }

        val mBytes = manifestBytes
        val encBytes = encryptedPayloadBytes
        if (mBytes == null || encBytes == null) {
            return RestorePreviewResult(false, errorMessage = "Invalid backup structure (missing manifest.json or payload.enc).")
        }

        val manifest = try {
            json.decodeFromString<BackupArchiveManifest>(mBytes.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            return RestorePreviewResult(false, errorMessage = "Corrupt backup manifest.")
        }

        if (manifest.format != "VENOM_ENCRYPTED_BACKUP" || !manifest.encrypted) {
            return RestorePreviewResult(false, errorMessage = "Unsupported or unencrypted backup archive rejected.")
        }
        if (manifest.schemaVersion > EncryptedBackupPayload.CURRENT_SCHEMA_VERSION) {
            return RestorePreviewResult(
                false,
                errorMessage = "Incompatible backup schema v${manifest.schemaVersion}; please update Venom AI first."
            )
        }

        val actualSha = BuildStudioProjectRepository.sha256Hex(encBytes)
        if (!actualSha.equals(manifest.payloadSha256, ignoreCase = true)) {
            return RestorePreviewResult(false, errorMessage = "Integrity check failed: backup payload is corrupted or tampered.")
        }

        if (password.isEmpty()) {
            return RestorePreviewResult(false, manifest = manifest, errorMessage = "Enter backup password to decrypt and preview.")
        }

        val plainBytes = try {
            val salt = java.util.Base64.getDecoder().decode(manifest.saltBase64)
            val iv = java.util.Base64.getDecoder().decode(manifest.ivBase64)
            decryptAesGcm(encBytes, password, salt, iv)
        } catch (_: Exception) {
            return RestorePreviewResult(false, manifest = manifest, errorMessage = "Wrong password or tampered encrypted payload.")
        }

        val payload = try {
            json.decodeFromString<EncryptedBackupPayload>(plainBytes.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            return RestorePreviewResult(false, manifest = manifest, errorMessage = "Corrupted decrypted backup payload.")
        }

        return RestorePreviewResult(isValid = true, manifest = manifest, payload = payload)
    }

    private fun saveBackupHistory(history: List<BackupHistoryEntry>) {
        val f = File(backupDir, "backup_history.json")
        val tmp = File(backupDir, "backup_history.json.tmp")
        tmp.writeText(json.encodeToString(history), Charsets.UTF_8)
        if (!tmp.renameTo(f)) {
            f.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, 65_536, 256)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun encryptAesGcm(plain: ByteArray, password: String, salt: ByteArray, iv: ByteArray): ByteArray {
        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(plain)
    }

    private fun decryptAesGcm(ciphertext: ByteArray, password: String, salt: ByteArray, iv: ByteArray): ByteArray {
        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }
}
