package com.venomai.free.githubops

import java.time.Duration
import java.time.Instant
import java.util.Locale

/**
 * Pure Kotlin analyzer for Admin GitHub Ops:
 * - Secret redaction
 * - Error line extraction & concise Hinglish Fix Advisor
 * - Run/step transition detection for live Venom AI voice alerts
 * - Compact Live Build Snapshot formatter for Venom AI context injection
 */
object GitHubOpsLogAnalyzer {

    private val SECRET_REGEXES = listOf(
        Regex("ghp_[A-Za-z0-9_]{20,}"),
        Regex("github_pat_[A-Za-z0-9_]{20,}"),
        Regex("gho_[A-Za-z0-9_]{20,}"),
        Regex("(?i)(Authorization:\\s*(?:Bearer|token)\\s+)[^\\s\"']+"),
        Regex("(?i)(Bearer\\s+)[A-Za-z0-9._\\-]{20,}")
    )

    private val ERROR_KEYWORDS = listOf(
        "e: ",
        "FAILURE:",
        "FAILED",
        "AssertionError",
        "What went wrong:",
        "Execution failed for task",
        "Unresolved reference",
        "NullPointerException",
        "OutOfMemoryError",
        "No space left on device",
        "google-services.json",
        "Keystore",
        "lintVital",
        "Compilation error",
        "smart cast",
        "Type mismatch"
    )

    fun redactSecrets(input: String): String {
        var result = input
        SECRET_REGEXES.forEach { regex ->
            result = when {
                regex.pattern.contains("Authorization:") || regex.pattern.contains("Bearer") ->
                    regex.replace(result) { m -> "${m.groupValues[1]}[REDACTED]" }
                else -> regex.replace(result, "[REDACTED_TOKEN]")
            }
        }
        return result
    }

    fun extractErrorLines(rawLog: String, maxLines: Int = 18): List<String> {
        if (rawLog.isBlank()) return emptyList()
        val seen = linkedSetOf<String>()
        rawLog.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && ERROR_KEYWORDS.any { trimmed.contains(it, ignoreCase = false) || trimmed.contains(it, ignoreCase = true) }) {
                val cleaned = redactSecrets(trimmed).take(220)
                if (cleaned.isNotEmpty()) {
                    seen.add(cleaned)
                }
            }
        }
        return seen.take(maxLines)
    }

    fun buildFixAdvice(jobName: String, errorLines: List<String>, rawLog: String): Pair<String, String> {
        val haystack = (errorLines.joinToString("\n") + "\n" + rawLog.takeLast(8000)).lowercase(Locale.ROOT)
        return when {
            haystack.contains("smart cast") || haystack.contains("only safe (?.) or non-null") -> {
                "Kotlin smart-cast error mila hai — nullable variable ko local `val` mein copy karke use karo (`val p = prefs ?: return`)." to
                    "Build $jobName smart-cast error ki wajah se fail hua hai. Nullable property ko local val mein assign karke fix karo."
            }
            haystack.contains("unresolved reference") -> {
                "Missing import ya galat symbol name mila hai — referenced class/function import aur spelling verify karo." to
                    "Build $jobName unresolved reference error se fail hua hai. Missing import ya typo check karo."
            }
            haystack.contains("type mismatch") -> {
                "Kotlin type mismatch error hai — function parameter ya return type exact match karo." to
                    "Build $jobName type mismatch ki wajah se ruk gaya hai."
            }
            haystack.contains("assertionerror") || (haystack.contains("testdebugunittest") && haystack.contains("failed")) -> {
                "Unit test assertion fail hui hai — recent logic change ke against failing test check karo." to
                    "Build $jobName mein unit test fail hua hai. Log viewer mein exact AssertionError dekho."
            }
            haystack.contains("keystore") || haystack.contains("signingconfig") -> {
                "Release keystore ya signing secret issue hai — GitHub Secrets mein `KEYSTORE_FILE`, password aur alias verify karo." to
                    "Build $jobName release signing error se fail hua hai."
            }
            haystack.contains("google-services.json") -> {
                "Firebase `google-services.json` missing ya invalid hai — secret encoding verify karo." to
                    "Build $jobName google-services dot json error se fail hua hai."
            }
            haystack.contains("no space left on device") -> {
                "GitHub runner disk full ho gayi — unnecessary cache/artifacts clean karo." to
                    "GitHub runner par disk space khatam ho gaya tha."
            }
            haystack.contains("outofmemoryerror") || haystack.contains("gc overhead") -> {
                "Gradle memory limit hit hui — `--no-daemon` aur `-Xmx` tuning check karo." to
                    "Build $jobName OutOfMemory error se fail hua hai."
            }
            errorLines.isNotEmpty() -> {
                val top = errorLines.first().take(120)
                "Exact failure line mili: $top — full log check karke isi line ko fix karo." to
                    "Build $jobName fail ho gaya hai. Main error line log viewer mein highlight kar di hai."
            }
            else -> {
                "Log mein obvious error pattern nahi mila — full log mein search karke last 50 lines dekho." to
                    "Build $jobName fail hua hai, lekin exact pattern match nahi mila. Full log khol kar dekho."
            }
        }
    }

    fun analyzeLog(runId: Long, jobId: Long, jobName: String, rawLog: String, truncated: Boolean): GitHubLogAnalysis {
        val safeRaw = redactSecrets(rawLog)
        val errors = extractErrorLines(safeRaw)
        val (advice, spoken) = buildFixAdvice(jobName, errors, safeRaw)
        return GitHubLogAnalysis(
            runId = runId,
            jobId = jobId,
            jobName = jobName,
            rawLog = safeRaw,
            truncated = truncated,
            errorLines = errors,
            fixAdviceHinglish = advice,
            spokenSummary = spoken
        )
    }

    fun detectTransition(
        previousStatusKey: String?,
        run: GitHubRunItem,
        jobs: List<GitHubJobItem>,
        config: GitHubOpsConfig,
        alreadyAnnouncedStep: (String) -> Boolean
    ): Pair<String, GitHubRunTransition?> {
        val currentKey = "${run.status}:${run.conclusion.orEmpty()}"
        if (previousStatusKey == null) {
            return currentKey to null
        }

        if (previousStatusKey != currentKey) {
            if (run.isRunning && !previousStatusKey.startsWith("in_progress") && !previousStatusKey.startsWith("queued") && config.alertBuildStarted) {
                return currentKey to GitHubRunTransition(
                    type = GitHubTransitionType.BUILD_STARTED,
                    runId = run.id,
                    runNumber = run.runNumber,
                    branch = run.headBranch,
                    spokenHinglish = "Boss, GitHub build number ${run.runNumber} branch ${run.headBranch} par start ho gaya hai. Main live monitor kar rahi hoon."
                )
            }
            if (run.isSuccess && config.alertBuildGreen) {
                return currentKey to GitHubRunTransition(
                    type = GitHubTransitionType.BUILD_GREEN,
                    runId = run.id,
                    runNumber = run.runNumber,
                    branch = run.headBranch,
                    spokenHinglish = "Good news boss! Build number ${run.runNumber} branch ${run.headBranch} par green pass ho gaya hai."
                )
            }
            if (run.isFailed && config.alertBuildFailed) {
                val failedStep = jobs.flatMap { it.steps }.firstOrNull { it.isCompletedFailure }?.name.orEmpty()
                val stepPart = if (failedStep.isNotBlank()) " Step '$failedStep' par error aaya." else ""
                return currentKey to GitHubRunTransition(
                    type = GitHubTransitionType.BUILD_FAILED,
                    runId = run.id,
                    runNumber = run.runNumber,
                    branch = run.headBranch,
                    stepName = failedStep,
                    spokenHinglish = "Alert boss! Build number ${run.runNumber} branch ${run.headBranch} par fail ho gaya.$stepPart Admin GitHub Ops mein log aur fix advisor ready hai."
                )
            }
        }

        if (run.isRunning && config.alertStepWarning) {
            val failedStep = jobs.flatMap { it.steps }.firstOrNull { it.isCompletedFailure }
            if (failedStep != null) {
                val stepKey = "${failedStep.number}_${failedStep.name}"
                if (!alreadyAnnouncedStep(stepKey)) {
                    return currentKey to GitHubRunTransition(
                        type = GitHubTransitionType.STEP_FAILED,
                        runId = run.id,
                        runNumber = run.runNumber,
                        branch = run.headBranch,
                        stepName = failedStep.name,
                        spokenHinglish = "Warning boss, build number ${run.runNumber} mein step '${failedStep.name}' fail hua hai."
                    )
                }
            }
        }

        return currentKey to null
    }

    fun computeDurationSeconds(startedAt: String?, completedAt: String?, nowMs: Long = System.currentTimeMillis()): Long? {
        if (startedAt.isNullOrBlank()) return null
        return runCatching {
            val start = Instant.parse(startedAt)
            val end = if (!completedAt.isNullOrBlank()) Instant.parse(completedAt) else Instant.ofEpochMilli(nowMs)
            Duration.between(start, end).seconds.coerceAtLeast(0L)
        }.getOrNull()
    }

    fun formatDuration(seconds: Long?): String {
        if (seconds == null || seconds < 0L) return "—"
        val m = seconds / 60L
        val s = seconds % 60L
        return if (m > 0L) "${m}m ${s}s" else "${s}s"
    }

    fun buildLivePromptBlock(snapshot: GitHubOpsSnapshot, nowMs: Long = System.currentTimeMillis()): String {
        val run = snapshot.selectedRun ?: snapshot.runs.firstOrNull() ?: return ""
        val allSteps = snapshot.jobs.flatMap { it.steps }
        val passed = allSteps.count { it.isCompletedSuccess }
        val failedStep = allSteps.firstOrNull { it.isCompletedFailure }
        val runningStep = allSteps.firstOrNull { it.isRunning }
        val elapsed = formatDuration(computeDurationSeconds(run.runStartedAt ?: run.createdAt, if (run.isRunning) null else run.updatedAt, nowMs))
        val statusLabel = if (run.isRunning) run.status.uppercase(Locale.ROOT) else (run.conclusion ?: run.status).uppercase(Locale.ROOT)
        val sb = StringBuilder()
        sb.append("[ADMIN GITHUB OPS — LIVE READ-ONLY BUILD SNAPSHOT]\n")
        sb.append("Repo: ${snapshot.config.owner}/${snapshot.config.repo}\n")
        sb.append("Latest Run: #${run.runNumber} (${run.displayTitle}) | Branch: ${run.headBranch} | SHA: ${run.shortSha}\n")
        sb.append("Status: $statusLabel | Elapsed: $elapsed | Steps: $passed/${allSteps.size} passed\n")
        if (runningStep != null) {
            sb.append("Active Running Step: ${runningStep.name}\n")
        }
        if (failedStep != null) {
            sb.append("Failed Step: ${failedStep.name}\n")
        }
        snapshot.activeLogAnalysis?.let { log ->
            if (log.fixAdviceHinglish.isNotBlank()) {
                sb.append("Fix Advisor: ${log.fixAdviceHinglish}\n")
            }
        }
        sb.append("Note: Strict GET-only monitor. Answer Boss naturally in Hinglish if asked about build status.")
        return sb.toString()
    }
}
