package com.venomai.free.githubops

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Process-wide runtime controller for Admin GitHub Ops (Read-Only).
 * Manages adaptive polling, thermal throttling, ETag-cached refreshes,
 * live transition alerts, and Venom AI Live Build Snapshot injection.
 */
object GitHubOpsRuntime {

    private var storeRef: GitHubOpsStore? = null
    private val api = GitHubOpsApiClient()
    private var monitorJob: Job? = null

    private val _state = MutableStateFlow(GitHubOpsSnapshot())
    val state: StateFlow<GitHubOpsSnapshot> = _state.asStateFlow()

    @Synchronized
    fun ensure(context: Context): GitHubOpsStore {
        val existing = storeRef
        if (existing != null) return existing
        val created = GitHubOpsStore(context.applicationContext)
        storeRef = created
        _state.update {
            it.copy(
                config = created.loadConfig(),
                hasPat = created.hasPat(),
                maskedPat = created.maskedPat()
            )
        }
        return created
    }

    fun updateConfig(context: Context, newConfig: GitHubOpsConfig) {
        val store = ensure(context)
        store.saveConfig(newConfig)
        _state.update { it.copy(config = store.loadConfig()) }
    }

    fun savePat(context: Context, rawPat: String): Boolean {
        val store = ensure(context)
        val ok = store.savePat(rawPat)
        _state.update {
            it.copy(
                hasPat = store.hasPat(),
                maskedPat = store.maskedPat(),
                connectionMessage = if (ok) "PAT encrypted & saved locally." else "Failed to encrypt PAT (keystore unavailable).",
                connectionOk = ok
            )
        }
        return ok
    }

    fun clearPat(context: Context) {
        val store = ensure(context)
        store.clearPat()
        _state.update {
            it.copy(
                hasPat = false,
                maskedPat = "",
                connectionMessage = "PAT removed.",
                connectionOk = null
            )
        }
    }

    suspend fun testConnection(context: Context): GitHubConnectionResult {
        val store = ensure(context)
        _state.update { it.copy(isTestingConnection = true, errorMessage = "") }
        val result = api.testConnection(store.getPat())
        _state.update {
            it.copy(
                isTestingConnection = false,
                connectionOk = result.ok,
                connectionMessage = result.message,
                rateLimit = if (result.rateLimit.isKnown) result.rateLimit else it.rateLimit
            )
        }
        return result
    }

    suspend fun refreshNow(
        context: Context,
        manual: Boolean = true,
        batteryTempCelsius: Float = 0f,
        onTransition: ((GitHubRunTransition) -> Unit)? = null
    ) {
        val store = ensure(context)
        val cfg = store.loadConfig()
        val pat = store.getPat()
        val throttled = batteryTempCelsius >= cfg.thermalThrottleCelsius && batteryTempCelsius > 0f

        _state.update {
            it.copy(
                config = cfg,
                hasPat = store.hasPat(),
                maskedPat = store.maskedPat(),
                isLoading = manual || it.runs.isEmpty(),
                errorMessage = "",
                thermalThrottled = throttled,
                batteryTempCelsius = batteryTempCelsius
            )
        }

        val runsRes = api.fetchRecentRuns(
            owner = cfg.owner,
            repo = cfg.repo,
            watchBranch = cfg.watchBranch,
            pat = pat,
            perPage = 15
        )
        runsRes.onSuccess { (runs, rl) ->
            val currentSelectedId = _state.value.selectedRun?.id
            val nextSelected = runs.firstOrNull { it.id == currentSelectedId } ?: runs.firstOrNull()
            var nextJobs = _state.value.jobs
            var nextRl = if (rl.isKnown) rl else _state.value.rateLimit

            if (nextSelected != null) {
                val jobsRes = api.fetchRunJobs(cfg.owner, cfg.repo, nextSelected.id, pat)
                jobsRes.onSuccess { (jobs, jRl) ->
                    nextJobs = jobs
                    if (jRl.isKnown) nextRl = jRl
                }
            } else {
                nextJobs = emptyList()
            }

            // Detect real-time transitions on latest run
            runs.firstOrNull()?.let { latest ->
                val prevKey = store.getLastStatus(latest.id)
                val jobsForLatest = if (nextSelected?.id == latest.id) nextJobs else emptyList()
                val (newKey, transition) = GitHubOpsLogAnalyzer.detectTransition(
                    previousStatusKey = prevKey,
                    run = latest,
                    jobs = jobsForLatest,
                    config = cfg,
                    alreadyAnnouncedStep = { stepKey -> store.hasAnnouncedStep(latest.id, stepKey) }
                )
                store.setLastStatus(latest.id, newKey)
                if (transition != null) {
                    if (transition.type == GitHubTransitionType.STEP_FAILED && transition.stepName.isNotBlank()) {
                        val step = jobsForLatest.flatMap { it.steps }.firstOrNull { it.name == transition.stepName }
                        if (step != null) {
                            store.markStepAnnounced(latest.id, "${step.number}_${step.name}")
                        }
                    }
                    onTransition?.invoke(transition)
                }
            }

            _state.update {
                it.copy(
                    isLoading = false,
                    lastCheckedMs = System.currentTimeMillis(),
                    rateLimit = nextRl,
                    runs = runs,
                    selectedRun = nextSelected,
                    jobs = nextJobs,
                    errorMessage = ""
                )
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isLoading = false,
                    lastCheckedMs = System.currentTimeMillis(),
                    errorMessage = GitHubOpsLogAnalyzer.redactSecrets(err.message ?: "Failed to fetch GitHub runs")
                )
            }
        }
    }

    suspend fun selectRun(context: Context, run: GitHubRunItem) {
        val store = ensure(context)
        val cfg = store.loadConfig()
        val pat = store.getPat()
        _state.update {
            it.copy(
                selectedRun = run,
                isLoading = true,
                activeLogAnalysis = if (it.activeLogAnalysis?.runId == run.id) it.activeLogAnalysis else null,
                errorMessage = ""
            )
        }
        val jobsRes = api.fetchRunJobs(cfg.owner, cfg.repo, run.id, pat)
        jobsRes.onSuccess { (jobs, rl) ->
            _state.update {
                it.copy(
                    isLoading = false,
                    jobs = jobs,
                    rateLimit = if (rl.isKnown) rl else it.rateLimit,
                    lastCheckedMs = System.currentTimeMillis()
                )
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = GitHubOpsLogAnalyzer.redactSecrets(err.message ?: "Failed to fetch jobs")
                )
            }
        }
    }

    suspend fun loadFailedLogs(context: Context, runId: Long, job: GitHubJobItem) {
        val store = ensure(context)
        val cfg = store.loadConfig()
        val pat = store.getPat()
        _state.update { it.copy(isLoadingLogs = true, errorMessage = "") }
        val logRes = api.fetchJobLogs(cfg.owner, cfg.repo, runId, job, pat)
        logRes.onSuccess { analysis ->
            _state.update {
                it.copy(
                    isLoadingLogs = false,
                    activeLogAnalysis = analysis
                )
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isLoadingLogs = false,
                    errorMessage = GitHubOpsLogAnalyzer.redactSecrets(err.message ?: "Could not load job logs")
                )
            }
        }
    }

    fun clearLogViewer() {
        _state.update { it.copy(activeLogAnalysis = null) }
    }

    fun startMonitoring(
        context: Context,
        scope: CoroutineScope,
        isAdminProvider: () -> Boolean,
        batteryTempProvider: () -> Float,
        onTransition: (GitHubRunTransition) -> Unit
    ) {
        monitorJob?.cancel()
        monitorJob = scope.launch(Dispatchers.IO) {
            val store = ensure(context)
            while (true) {
                val cfg = store.loadConfig()
                if (isAdminProvider() && cfg.autoPollEnabled) {
                    val temp = batteryTempProvider()
                    runCatching {
                        refreshNow(
                            context = context,
                            manual = false,
                            batteryTempCelsius = temp,
                            onTransition = onTransition
                        )
                    }
                    val baseSec = cfg.normalizedIntervalSeconds()
                    val effectiveSec = if (temp >= cfg.thermalThrottleCelsius && temp > 0f) 60 else baseSec
                    delay(effectiveSec * 1_000L)
                } else {
                    delay(15_000L)
                }
            }
        }
    }

    fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
    }

    fun buildLivePromptBlock(): String =
        GitHubOpsLogAnalyzer.buildLivePromptBlock(_state.value)
}
