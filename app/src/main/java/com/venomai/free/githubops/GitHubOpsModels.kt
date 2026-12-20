package com.venomai.free.githubops

import kotlinx.serialization.Serializable

@Serializable
data class GitHubOpsConfig(
    val owner: String = "mdshahiid09-bit",
    val repo: String = "venom-ai",
    val watchBranch: String = "",
    val autoPollEnabled: Boolean = true,
    val pollIntervalSeconds: Int = 15,
    val alertBuildStarted: Boolean = true,
    val alertBuildGreen: Boolean = true,
    val alertBuildFailed: Boolean = true,
    val alertStepWarning: Boolean = true,
    val thermalThrottleCelsius: Float = 40.5f
) {
    fun normalizedIntervalSeconds(): Int = when (pollIntervalSeconds) {
        15, 30, 60 -> pollIntervalSeconds
        else -> 15
    }
}

@Serializable
data class GitHubStepItem(
    val number: Int,
    val name: String,
    val status: String,
    val conclusion: String? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val durationSeconds: Long? = null
) {
    val isCompletedSuccess: Boolean get() = status == "completed" && conclusion == "success"
    val isCompletedFailure: Boolean get() = status == "completed" && (conclusion == "failure" || conclusion == "timed_out")
    val isCompletedCancelled: Boolean get() = status == "completed" && conclusion == "cancelled"
    val isCompletedSkipped: Boolean get() = status == "completed" && conclusion == "skipped"
    val isRunning: Boolean get() = status == "in_progress"
}

@Serializable
data class GitHubJobItem(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String? = null,
    val runnerName: String? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val htmlUrl: String? = null,
    val steps: List<GitHubStepItem> = emptyList()
) {
    val isFailed: Boolean get() = status == "completed" && (conclusion == "failure" || conclusion == "timed_out")
    val isRunning: Boolean get() = status == "in_progress"
    val isSuccess: Boolean get() = status == "completed" && conclusion == "success"
}

@Serializable
data class GitHubRunItem(
    val id: Long,
    val runNumber: Int,
    val name: String,
    val displayTitle: String,
    val headBranch: String,
    val headSha: String,
    val event: String,
    val status: String,
    val conclusion: String? = null,
    val htmlUrl: String,
    val createdAt: String,
    val updatedAt: String,
    val runStartedAt: String? = null,
    val actorLogin: String = ""
) {
    val shortSha: String get() = if (headSha.length > 7) headSha.take(7) else headSha
    val isRunning: Boolean get() = status == "in_progress" || status == "queued" || status == "waiting" || status == "requested"
    val isSuccess: Boolean get() = status == "completed" && conclusion == "success"
    val isFailed: Boolean get() = status == "completed" && (conclusion == "failure" || conclusion == "timed_out")
}

@Serializable
data class GitHubRateLimit(
    val remaining: Int = -1,
    val limit: Int = -1,
    val resetEpochSec: Long = 0L
) {
    val isKnown: Boolean get() = remaining >= 0 && limit > 0
}

@Serializable
data class GitHubConnectionResult(
    val ok: Boolean,
    val login: String = "",
    val message: String,
    val rateLimit: GitHubRateLimit = GitHubRateLimit()
)

@Serializable
data class GitHubLogAnalysis(
    val runId: Long,
    val jobId: Long,
    val jobName: String,
    val rawLog: String,
    val truncated: Boolean = false,
    val errorLines: List<String> = emptyList(),
    val fixAdviceHinglish: String = "",
    val spokenSummary: String = ""
)

enum class GitHubTransitionType {
    BUILD_STARTED,
    BUILD_GREEN,
    BUILD_FAILED,
    STEP_FAILED
}

data class GitHubRunTransition(
    val type: GitHubTransitionType,
    val runId: Long,
    val runNumber: Int,
    val branch: String,
    val stepName: String = "",
    val spokenHinglish: String
)

data class GitHubOpsSnapshot(
    val config: GitHubOpsConfig = GitHubOpsConfig(),
    val hasPat: Boolean = false,
    val maskedPat: String = "",
    val isLoading: Boolean = false,
    val isLoadingLogs: Boolean = false,
    val isTestingConnection: Boolean = false,
    val lastCheckedMs: Long = 0L,
    val connectionMessage: String = "",
    val connectionOk: Boolean? = null,
    val rateLimit: GitHubRateLimit = GitHubRateLimit(),
    val runs: List<GitHubRunItem> = emptyList(),
    val selectedRun: GitHubRunItem? = null,
    val jobs: List<GitHubJobItem> = emptyList(),
    val activeLogAnalysis: GitHubLogAnalysis? = null,
    val errorMessage: String = "",
    val thermalThrottled: Boolean = false,
    val batteryTempCelsius: Float = 0f
)
