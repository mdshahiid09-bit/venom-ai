package com.venomai.free.buildstudio.storage

import com.venomai.free.buildstudio.providers.BuildProviderType
import kotlinx.serialization.Serializable

enum class BuildProjectType(val id: String, val label: String) {
    WEBSITE("website", "Website"),
    ANDROID_APP("android_app", "Android App")
}

enum class BuildVerificationStatus(val label: String) {
    UNVERIFIED("Unverified"),
    VALIDATED("Validated"),
    VERIFIED_IN_CI("Verified in CI")
}

enum class ProjectSortOrder(val label: String) {
    UPDATED_DESC("Recent"),
    NAME_ASC("Name A-Z"),
    SIZE_DESC("Size")
}

@Serializable
data class BuildHostingMetadata(
    val providerLabel: String = "",
    val siteUrl: String = "",
    val customDomain: String = "",
    val lastDeployedAtMs: Long = 0L,
    val isVerifiedLive: Boolean = false,
    val lastVerificationStatus: String = ""
)

@Serializable
data class BuildProjectIntelligence(
    val purpose: String = "",
    val originalRequirements: String = "",
    val decisions: List<String> = emptyList(),
    val structureSummary: String = "",
    val implementedFeatures: List<String> = emptyList(),
    val pendingFeatures: List<String> = emptyList(),
    val plannedFeatures: List<String> = emptyList(),
    val modifications: List<String> = emptyList(),
    val lastBuildTestResult: String = "Unverified",
    val conversationHistory: List<String> = emptyList()
)

@Serializable
data class BuildProjectVersion(
    val versionId: String,
    val versionNumber: Int,
    val label: String,
    val promptSummary: String = "",
    val providerUsed: String = "",
    val modelUsed: String = "",
    val filesSnapshot: Map<String, String> = emptyMap(),
    val timestampMs: Long = 0L,
    val isAutoBackup: Boolean = false
)

@Serializable
data class BuildStudioProject(
    val id: String,
    val name: String,
    val type: BuildProjectType,
    val folder: String = "General",
    val tags: List<String> = emptyList(),
    val isFavorite: Boolean = false,
    val packageName: String = "",
    val preferredProvider: BuildProviderType? = null,
    val verificationStatus: BuildVerificationStatus = BuildVerificationStatus.UNVERIFIED,
    val hosting: BuildHostingMetadata = BuildHostingMetadata(),
    val intelligence: BuildProjectIntelligence = BuildProjectIntelligence(),
    val versions: List<BuildProjectVersion> = emptyList(),
    val currentVersionNumber: Int = 1,
    val undoCursorIndex: Int = -1,
    val zipArtifactFileName: String = "",
    val zipArtifactSizeBytes: Long = 0L,
    val zipArtifactSha256: String = "",
    val sizeBytes: Long = 0L,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    fun currentVersion(): BuildProjectVersion? {
        if (versions.isEmpty()) return null
        return versions.firstOrNull { it.versionNumber == currentVersionNumber } ?: versions.last()
    }

    fun canUndo(): Boolean {
        val idx = resolvedCursorIndex()
        return idx > 0
    }

    fun canRedo(): Boolean {
        val idx = resolvedCursorIndex()
        return idx in 0 until versions.lastIndex
    }

    fun resolvedCursorIndex(): Int {
        if (versions.isEmpty()) return -1
        if (undoCursorIndex in versions.indices) return undoCursorIndex
        val byVer = versions.indexOfFirst { it.versionNumber == currentVersionNumber }
        return if (byVer >= 0) byVer else versions.lastIndex
    }
}

@Serializable
data class BuildStudioProjectsIndex(
    val schemaVersion: Int = 1,
    val projects: List<BuildStudioProject> = emptyList()
)

data class BuildStudioStorageUsage(
    val projectCount: Int,
    val websiteCount: Int,
    val androidCount: Int,
    val totalBytesUsed: Long,
    val availableBytesOnDevice: Long
) {
    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(java.util.Locale.US, "%.2f MB", mb)
            val gb = mb / 1024.0
            return String.format(java.util.Locale.US, "%.2f GB", gb)
        }
    }
}

sealed interface ProjectSaveResult {
    data class Success(val project: BuildStudioProject) : ProjectSaveResult
    data class NameConflict(val existingProject: BuildStudioProject, val message: String) : ProjectSaveResult
    data class Error(val message: String) : ProjectSaveResult
}

data class ExportFileResult(
    val success: Boolean,
    val locationLabel: String,
    val message: String,
    val bytesWritten: Long = 0L
)
