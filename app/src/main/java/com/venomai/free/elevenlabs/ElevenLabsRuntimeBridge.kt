package com.venomai.free.elevenlabs

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.google.firebase.auth.FirebaseAuth
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveAudioEngine
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.keyboard.VenomKeyboardBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class ElevenLabsStudioUiState(
    val config: ElevenLabsAccountConfig = ElevenLabsAccountConfig(),
    val runtime: ElevenLabsRuntimeSnapshot = ElevenLabsRuntimeSnapshot(),
    val quota: ElevenLabsQuotaInfo? = null,
    val quotaStatusLabel: String = "Quota not checked",
    val myVoices: List<ElevenLabsVoiceItem> = emptyList(),
    val isLoadingVoices: Boolean = false,
    val isLoadingQuota: Boolean = false,
    val isValidatingVoice: Boolean = false,
    val isPreviewPlaying: Boolean = false,
    val isLiveSessionActive: Boolean = false,
    val statusMessage: String? = null,
    val lastLookedUpVoice: ElevenLabsVoiceItem? = null
)

/**
 * Process-scoped host for ElevenLabs Studio attached to the main Gemini Live session ONLY.
 *
 * Keeps VenomViewModel.kt minimal (single listener wrapper line) and handles:
 * - Per-account EncryptedSharedPreferences vault + FirebaseAuth.AuthStateListener logout/switch cleanup.
 * - Single-voice AudioRouter bound to LiveAudioEngine's single AudioTrack sink.
 * - Strict zero-overhead passthrough when toggle is OFF.
 * - Preview playback (unauthenticated preview_url OR short test synthesis), disabled during live sessions.
 */
object ElevenLabsRuntime {
    private const val SOURCE_ID_GEMINI = 1
    private const val SOURCE_ID_ELEVEN = 2
    private const val DRAIN_POLL_MS = 45L
    private const val DRAIN_MAX_WAIT_MS = 15_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)
    private val authListenerAttached = AtomicBoolean(false)

    @Volatile private var appContext: Context? = null
    @Volatile private var configRepo: ElevenLabsConfigRepository? = null
    @Volatile private var apiClient: ElevenLabsApiClient = ElevenLabsApiClient()
    @Volatile private var audioRouter: ElevenLabsAudioRouter? = null
    @Volatile private var audioEngineProvider: (() -> LiveAudioEngine)? = null
    @Volatile private var uiStateUpdater: (((VenomUiState) -> VenomUiState) -> Unit)? = null
    @Volatile private var onAudioTimestampAndCount: ((Long) -> Unit)? = null
    @Volatile private var logSink: ((String) -> Unit)? = null
    @Volatile private var boundEngine: LiveAudioEngine? = null
    @Volatile private var activeMediaPlayer: MediaPlayer? = null
    @Volatile private var activePreviewTrack: AudioTrack? = null
    @Volatile private var activePreviewTempFile: File? = null
    private var drainWatcherJob: Job? = null
    @Volatile private var pendingTurnComplete: Pair<Long, (() -> Unit)>? = null
    private val lastAuthUid = java.util.concurrent.atomic.AtomicReference<String?>(null)
    private val activePreviewToken = AtomicLong(0L)

    private val _studioState = MutableStateFlow(ElevenLabsStudioUiState())
    val studioState: StateFlow<ElevenLabsStudioUiState> = _studioState.asStateFlow()

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        if (initialized.compareAndSet(false, true)) {
            appContext = ctx
            val repo = ElevenLabsConfigRepository(AndroidEncryptedElevenLabsVault(ctx))
            configRepo = repo
            val router = ElevenLabsAudioRouter(
                sink = object : RoutedAudioSink {
                    override fun enqueue(chunk: RoutedAudioChunk): Boolean {
                        val engine = boundEngine ?: audioEngineProvider?.invoke() ?: return false
                        val sourceId = if (chunk.source == VoiceRoute.ELEVEN) SOURCE_ID_ELEVEN else SOURCE_ID_GEMINI
                        val ok = engine.enqueueRoutedOutputPcm(chunk.pcmBytes, chunk.epoch, sourceId)
                        if (ok) {
                            val nowMs = System.currentTimeMillis()
                            onAudioTimestampAndCount?.invoke(nowMs)
                            VenomKeyboardBridge.setAssistantSpeaking(true, nowMs)
                            uiStateUpdater?.invoke { updater ->
                                updater.copy(
                                    connectionState = LiveConnectionState.SPEAKING,
                                    statusMessage = "Speaking",
                                    telemetry = updater.telemetry.copy(
                                        packetsReceived = updater.telemetry.packetsReceived + 1
                                    )
                                )
                            }
                        }
                        return ok
                    }

                    override fun pauseAndFlushAudioTrack() {
                        val engine = boundEngine ?: audioEngineProvider?.invoke() ?: return
                        engine.flushAudioTrackOnlyForRouter()
                    }

                    override fun hasPendingAudioToDrain(): Boolean {
                        val engine = boundEngine ?: audioEngineProvider?.invoke() ?: return false
                        return engine.hasPendingAudioToDrainForEleven()
                    }
                },
                streamFactory = { epoch, voiceId, modelId, settings, callbacks ->
                    val key = configRepo?.getApiKeyInMemory().orEmpty()
                    val ws = ElevenLabsTurnWebSocket(
                        apiClient = apiClient,
                        epoch = epoch,
                        apiKey = key,
                        voiceId = voiceId,
                        modelId = modelId,
                        voiceSettings = settings,
                        callbacks = callbacks,
                        scope = scope
                    )
                    object : ElevenLabsStreamTransport {
                        override fun sendChunk(textEndingWithSpace: String, flush: Boolean) = ws.sendChunk(textEndingWithSpace, flush)
                        override fun sendEndOfStreamOnce() = ws.sendEndOfStreamOnce()
                        override fun cancel() = ws.cancel()
                    }
                },
                onErrorChanged = { err ->
                    publishState(bannerError = err, updateBanner = true)
                    if (err != null) {
                        logSink?.invoke("ERROR: ${err.kind} - ${err.userMessage}")
                    }
                },
                onFallbackBadgeChanged = { fallbackActive ->
                    publishState(fallbackBadge = fallbackActive)
                },
                onTurnDrainReady = { readyEpoch ->
                    maybeRunDeferredTurnComplete(readyEpoch)
                }
            )
            audioRouter = router
            syncAuthAccountState(readCurrentFirebaseUid())
        }
        attachAuthStateListenerOnce()
    }

    /**
     * Wraps VenomViewModel's GeminiLiveClient.Listener via Kotlin `by` delegation.
     * When toggle is OFF, calls delegate methods identically with zero route changes.
     */
    fun wrapListener(
        context: Context,
        audioEngineProvider: () -> LiveAudioEngine,
        isSleepMutedProvider: () -> Boolean,
        onRoutedAudioPlayed: (Long) -> Unit,
        uiStateUpdater: ((VenomUiState) -> VenomUiState) -> Unit,
        logSink: (String) -> Unit,
        delegate: GeminiLiveClient.Listener
    ): GeminiLiveClient.Listener {
        ensureInitialized(context)
        this.audioEngineProvider = audioEngineProvider
        this.onAudioTimestampAndCount = onRoutedAudioPlayed
        this.uiStateUpdater = uiStateUpdater
        this.logSink = logSink
        return ElevenLabsDelegatingListener(
            delegate = delegate,
            isSleepMutedProvider = isSleepMutedProvider,
            onSetup = {
                bindAudioEngineIfAvailable()
                syncLiveSessionFlag(true)
            },
            onDisconnectedOrError = {
                cancelPendingTurnComplete()
                audioRouter?.flush("session_end")
                syncEngineModeFlag()
                syncLiveSessionFlag(false)
            }
        )
    }

    fun syncLiveSessionFlag(active: Boolean) {
        _studioState.update { it.copy(isLiveSessionActive = active) }
        if (active) stopPreviewPlayback()
    }

    fun bindAudioEngineIfAvailable() {
        val engine = runCatching { audioEngineProvider?.invoke() }.getOrNull() ?: return
        if (boundEngine === engine) return
        boundEngine = engine
        engine.setElevenLabsSinkGate(object : LiveAudioEngine.AudioSinkGate {
            override fun canWrite(epoch: Long, sourceId: Int): Boolean {
                val route = if (sourceId == SOURCE_ID_ELEVEN) VoiceRoute.ELEVEN else VoiceRoute.GEMINI
                return audioRouter?.canWriteUnderSinkLock(epoch, route) ?: true
            }

            override fun onFlushEpochIncrementLocked() {
                audioRouter?.incrementEpochOnlyLocked()
            }

            override fun onFlushAfterUnlock() {
                cancelPendingTurnComplete()
                audioRouter?.flush("audio_engine_flush", flushAudioTrack = false)
                syncEngineModeFlag()
            }

            override fun isRoutedSpeakingOrBuffering(): Boolean =
                audioRouter?.isElevenTurnSpeakingOrBuffering() ?: false
        })
        syncEngineModeFlag()
    }

    private fun attachAuthStateListenerOnce() {
        if (!authListenerAttached.compareAndSet(false, true)) return
        runCatching {
            FirebaseAuth.getInstance().addAuthStateListener { auth ->
                val nextUid = auth.currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() }
                syncAuthAccountState(nextUid)
            }
        }.onFailure {
            authListenerAttached.set(false)
        }
    }

    private fun readCurrentFirebaseUid(): String? = runCatching {
        FirebaseAuth.getInstance().currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun syncAuthAccountState(nextUid: String?) {
        val prevUid = lastAuthUid.getAndSet(nextUid)
        if (prevUid != nextUid) {
            // Order required by security spec: flush() FIRST, then clear key & delete old account file.
            cancelPendingTurnComplete()
            stopPreviewPlayback()
            audioRouter?.flush("auth_state_change")
            if (prevUid != null) {
                configRepo?.clearAndDeleteAccount(prevUid)
            }
            configRepo?.setActiveAccount(nextUid)
            pushRouterConfig("auth_switch")
            _studioState.update {
                it.copy(
                    quota = null,
                    quotaStatusLabel = if (nextUid == null) "Sign in required" else "Quota not checked",
                    myVoices = emptyList(),
                    lastLookedUpVoice = null,
                    statusMessage = null
                )
            }
            publishState(bannerError = null, updateBanner = true, fallbackBadge = false)
        } else if (nextUid != null && configRepo?.activeAccountId() == null) {
            configRepo?.setActiveAccount(nextUid)
            pushRouterConfig("auth_init")
            publishState()
        }
    }

    private fun pushRouterConfig(reason: String) {
        val repo = configRepo ?: return
        val cfg = repo.currentConfig()
        val active = cfg.activeProfile()
        val hasKey = repo.hasApiKey()
        val routerCfg = AudioRouterConfig(
            enabled = cfg.enabled && hasKey && active?.isValidatedForSelectedModel == true,
            voiceId = active?.voiceId.orEmpty(),
            modelId = active?.modelId ?: ElevenLabsModelWhitelist.DEFAULT_MODEL_ID,
            voiceSettings = active?.settings ?: ElevenLabsVoiceSettings(),
            allowGeminiFallback = cfg.allowGeminiFallback
        )
        audioRouter?.updateConfig(routerCfg, reason)
        if (reason in setOf("toggle_on", "toggle_off", "voice_changed", "model_changed", "profile_switched", "profile_deleted", "key_cleared")) {
            val pending = synchronized(this) {
                val p = pendingTurnComplete
                pendingTurnComplete = null
                p
            }
            if (pending != null) {
                drainWatcherJob?.cancel()
                drainWatcherJob = null
                pending.second.invoke()
            }
        }
        syncEngineModeFlag()
    }

    private fun syncEngineModeFlag() {
        val engine = boundEngine ?: runCatching { audioEngineProvider?.invoke() }.getOrNull()
        val router = audioRouter
        val activeEleven = router != null && (
            router.effectiveConfiguredRoute() == VoiceRoute.ELEVEN ||
                (router.isTurnActive() && router.currentTurnRoute() == VoiceRoute.ELEVEN)
            )
        engine?.setElevenLabsModeActive(activeEleven)
    }

    private fun publishState(
        bannerError: ElevenLabsError? = _studioState.value.runtime.bannerError,
        updateBanner: Boolean = false,
        fallbackBadge: Boolean = audioRouter?.isFallbackBadgeActive() ?: false,
        statusNote: String? = null
    ) {
        val repo = configRepo
        val cfg = repo?.currentConfig() ?: ElevenLabsAccountConfig()
        val active = cfg.activeProfile()
        val hasKey = repo?.hasApiKey() ?: false
        val effectiveRoute = audioRouter?.effectiveConfiguredRoute() ?: VoiceRoute.GEMINI
        val nextBanner = if (updateBanner) bannerError else _studioState.value.runtime.bannerError
        val runtimeSnap = ElevenLabsRuntimeSnapshot(
            enabled = cfg.enabled,
            activeRoute = effectiveRoute,
            isFallbackGeminiActive = fallbackBadge,
            activeVoiceLabel = active?.let { it.voiceName.ifBlank { it.name } }.orEmpty(),
            activeModelId = active?.modelId ?: ElevenLabsModelWhitelist.DEFAULT_MODEL_ID,
            bannerError = nextBanner,
            keyLast4 = repo?.keyLast4().orEmpty(),
            hasKey = hasKey,
            accountScopeLabel = if (repo?.activeAccountId() != null) "signed_in" else "signed_out",
            keystoreWarning = repo?.keystoreWarning(),
            statusNote = statusNote
        )
        _studioState.update { it.copy(config = cfg, runtime = runtimeSnap) }
    }

    // ---- Studio UI Actions ----

    fun refreshFromAuth(context: Context) {
        ensureInitialized(context)
        val uid = readCurrentFirebaseUid()
        if (uid != lastAuthUid.get()) {
            syncAuthAccountState(uid)
        } else {
            configRepo?.setActiveAccount(uid)
            publishState()
        }
    }

    fun saveApiKey(rawKey: String) {
        val repo = configRepo ?: return
        repo.saveApiKey(rawKey)
            .onSuccess { last4 ->
                pushRouterConfig("key_saved")
                _studioState.update {
                    it.copy(statusMessage = "API key saved securely (${ElevenLabsKeyMasker.displaySavedSummary(last4)}).")
                }
                publishState(bannerError = null, updateBanner = true)
            }
            .onFailure { err ->
                _studioState.update { it.copy(statusMessage = err.message) }
                publishState(bannerError = null, updateBanner = true)
            }
    }

    fun clearApiKey() {
        val repo = configRepo ?: return
        audioRouter?.flush("key_cleared", dropRemainingTurn = true)
        repo.clearApiKey()
        pushRouterConfig("key_cleared")
        _studioState.update {
            it.copy(
                quota = null,
                quotaStatusLabel = "Quota not checked",
                myVoices = emptyList(),
                statusMessage = "ElevenLabs API key cleared and toggle turned OFF."
            )
        }
        publishState(bannerError = null, updateBanner = true, fallbackBadge = false)
    }

    fun setEnabled(enabled: Boolean) {
        val repo = configRepo ?: return
        repo.setEnabled(enabled)
            .onSuccess {
                pushRouterConfig(if (enabled) "toggle_on" else "toggle_off")
                _studioState.update {
                    it.copy(
                        statusMessage = if (enabled) {
                            "ElevenLabs voice enabled. Gemini audio will be muted on the next turn."
                        } else {
                            "ElevenLabs voice turned OFF. Gemini voice active from next turn."
                        }
                    )
                }
                publishState(bannerError = null, updateBanner = true, fallbackBadge = false)
            }
            .onFailure { err ->
                _studioState.update { it.copy(statusMessage = err.message) }
                publishState()
            }
    }

    fun setAllowGeminiFallback(allow: Boolean) {
        val repo = configRepo ?: return
        repo.setAllowGeminiFallback(allow)
        pushRouterConfig("fallback_setting_changed")
        _studioState.update {
            it.copy(
                statusMessage = if (allow) {
                    "Fallback to Gemini ON (pre-audio replay / mid-speech next turn)."
                } else {
                    "Fallback to Gemini OFF (errors keep turn silent with banner)."
                }
            )
        }
        publishState()
    }

    fun addProfile(name: String, voiceId: String, voiceName: String, modelId: String) {
        val repo = configRepo ?: return
        repo.addProfile(name, voiceId, voiceName, modelId)
            .onSuccess {
                pushRouterConfig("profile_added")
                _studioState.update {
                    it.copy(statusMessage = "Profile added. Run Test Synthesis to validate before enabling.")
                }
                publishState(bannerError = null, updateBanner = true)
            }
            .onFailure { err -> _studioState.update { it.copy(statusMessage = err.message) } }
    }

    fun renameProfile(profileId: String, newName: String) {
        val repo = configRepo ?: return
        repo.renameProfile(profileId, newName)
            .onSuccess {
                _studioState.update { it.copy(statusMessage = "Profile renamed.") }
                publishState()
            }
            .onFailure { err -> _studioState.update { it.copy(statusMessage = err.message) } }
    }

    fun selectProfile(profileId: String) {
        val repo = configRepo ?: return
        repo.selectProfile(profileId)
            .onSuccess {
                pushRouterConfig("profile_switched")
                _studioState.update { it.copy(statusMessage = "Active profile switched (applies from next turn).") }
                publishState(bannerError = null, updateBanner = true, fallbackBadge = false)
            }
            .onFailure { err -> _studioState.update { it.copy(statusMessage = err.message) } }
    }

    fun deleteProfile(profileId: String) {
        val repo = configRepo ?: return
        repo.deleteProfile(profileId)
            .onSuccess { outcome ->
                pushRouterConfig("profile_deleted")
                _studioState.update { it.copy(statusMessage = outcome.message) }
                publishState(bannerError = null, updateBanner = true, fallbackBadge = false)
            }
            .onFailure { err -> _studioState.update { it.copy(statusMessage = err.message) } }
    }

    fun updateActiveProfileModel(modelId: String) {
        val repo = configRepo ?: return
        val active = repo.currentConfig().activeProfile() ?: return
        repo.updateProfile(profileId = active.id, modelId = modelId)
            .onSuccess {
                pushRouterConfig("model_changed")
                _studioState.update {
                    it.copy(statusMessage = "Model updated to $modelId. Run Test Synthesis to re-validate.")
                }
                publishState(bannerError = null, updateBanner = true, fallbackBadge = false)
            }
            .onFailure { err -> _studioState.update { it.copy(statusMessage = err.message) } }
    }

    fun updateActiveProfileVoice(voiceId: String, voiceName: String) {
        val repo = configRepo ?: return
        val active = repo.currentConfig().activeProfile() ?: return
        repo.updateProfile(profileId = active.id, voiceId = voiceId, voiceName = voiceName)
            .onSuccess {
                pushRouterConfig("voice_changed")
                _studioState.update {
                    it.copy(statusMessage = "Voice changed. Run Test Synthesis to validate with the selected model.")
                }
                publishState(bannerError = null, updateBanner = true, fallbackBadge = false)
            }
            .onFailure { err -> _studioState.update { it.copy(statusMessage = err.message) } }
    }

    fun updateActiveProfileSettings(settings: ElevenLabsVoiceSettings) {
        val repo = configRepo ?: return
        val active = repo.currentConfig().activeProfile() ?: return
        repo.updateProfile(profileId = active.id, settings = settings)
            .onSuccess {
                pushRouterConfig("settings_changed")
                publishState()
            }
    }

    fun clearBannerError() {
        publishState(bannerError = null, updateBanner = true)
    }

    fun clearStatusMessage() {
        _studioState.update { it.copy(statusMessage = null) }
    }

    fun fetchMyVoices() {
        val key = configRepo?.getApiKeyInMemory() ?: run {
            _studioState.update { it.copy(statusMessage = "Save your ElevenLabs API key first.") }
            return
        }
        scope.launch {
            _studioState.update { it.copy(isLoadingVoices = true, statusMessage = null) }
            val result = apiClient.fetchMyVoices(key)
            result.onSuccess { list ->
                _studioState.update {
                    it.copy(
                        isLoadingVoices = false,
                        myVoices = list,
                        statusMessage = "Loaded ${list.size} voice(s) from your account."
                    )
                }
                publishState(bannerError = null, updateBanner = true)
            }.onFailure { err ->
                val mapped = (err as? ElevenLabsApiException)?.error
                    ?: ElevenLabsErrorMapper.fromThrowable(err, key)
                _studioState.update { it.copy(isLoadingVoices = false, statusMessage = mapped.userMessage) }
                publishState(bannerError = mapped, updateBanner = true)
            }
        }
    }

    fun lookupVoiceById(voiceId: String) {
        val key = configRepo?.getApiKeyInMemory() ?: run {
            _studioState.update { it.copy(statusMessage = "Save your ElevenLabs API key first.") }
            return
        }
        scope.launch {
            _studioState.update { it.copy(isValidatingVoice = true, lastLookedUpVoice = null, statusMessage = null) }
            apiClient.lookupVoiceById(key, voiceId)
                .onSuccess { item ->
                    _studioState.update {
                        it.copy(
                            isValidatingVoice = false,
                            lastLookedUpVoice = item,
                            statusMessage = "Found '${item.name}'. Run Test Synthesis to verify your plan can synthesize with it."
                        )
                    }
                    publishState(bannerError = null, updateBanner = true)
                }
                .onFailure { err ->
                    val mapped = (err as? ElevenLabsApiException)?.error
                        ?: ElevenLabsErrorMapper.fromThrowable(err, key)
                    _studioState.update { it.copy(isValidatingVoice = false, statusMessage = mapped.userMessage) }
                    publishState(bannerError = mapped, updateBanner = true)
                }
        }
    }

    fun fetchQuota() {
        val key = configRepo?.getApiKeyInMemory() ?: run {
            _studioState.update { it.copy(quota = null, quotaStatusLabel = "Quota unavailable") }
            return
        }
        scope.launch {
            _studioState.update { it.copy(isLoadingQuota = true) }
            when (val res = apiClient.fetchSubscriptionQuota(key)) {
                is QuotaFetchResult.Available -> {
                    _studioState.update {
                        it.copy(
                            isLoadingQuota = false,
                            quota = res.quota,
                            quotaStatusLabel = "Quota: ${res.quota.remainingCharacters} / ${res.quota.characterLimit} chars" +
                                if (res.quota.tier.isNotBlank()) " (${res.quota.tier})" else ""
                        )
                    }
                }
                is QuotaFetchResult.Unavailable -> {
                    // Missing permission MUST NOT mark key invalid.
                    _studioState.update {
                        it.copy(
                            isLoadingQuota = false,
                            quota = null,
                            quotaStatusLabel = "Quota unavailable"
                        )
                    }
                }
                is QuotaFetchResult.Failed -> {
                    _studioState.update {
                        it.copy(
                            isLoadingQuota = false,
                            quota = null,
                            quotaStatusLabel = "Quota unavailable"
                        )
                    }
                    publishState(bannerError = res.error, updateBanner = true)
                }
            }
        }
    }

    /**
     * Plays a voice's `preview_url` strictly WITHOUT sending `xi-api-key`.
     * Blocked while a live session is active.
     */
    fun playPreviewUrl(previewUrl: String) {
        if (_studioState.value.isLiveSessionActive) {
            _studioState.update { it.copy(statusMessage = "Preview disabled while a live voice session is active.") }
            return
        }
        val ctx = appContext ?: return
        stopPreviewPlayback()
        val token = activePreviewToken.incrementAndGet()
        scope.launch {
            _studioState.update { it.copy(isPreviewPlaying = true, statusMessage = "Loading voice preview...") }
            apiClient.downloadPreviewAudio(previewUrl)
                .onSuccess { bytes ->
                    if (activePreviewToken.get() != token || _studioState.value.isLiveSessionActive) return@onSuccess
                    val tmpFile = File.createTempFile("el_prev_", ".mp3", ctx.cacheDir)
                    tmpFile.writeBytes(bytes)
                    activePreviewTempFile = tmpFile
                    withContext(Dispatchers.Main) {
                        if (activePreviewToken.get() != token) {
                            tmpFile.delete()
                            return@withContext
                        }
                        val mp = MediaPlayer()
                        activeMediaPlayer = mp
                        runCatching {
                            mp.setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            mp.setDataSource(tmpFile.absolutePath)
                            mp.setOnCompletionListener { stopPreviewPlayback() }
                            mp.setOnErrorListener { _, _, _ ->
                                stopPreviewPlayback()
                                true
                            }
                            mp.prepare()
                            mp.start()
                            _studioState.update { it.copy(statusMessage = "Playing preview (no API key sent).") }
                        }.onFailure {
                            stopPreviewPlayback()
                            _studioState.update { it.copy(statusMessage = "Could not play preview audio.") }
                        }
                    }
                }
                .onFailure { err ->
                    _studioState.update { it.copy(isPreviewPlaying = false, statusMessage = err.message) }
                }
        }
    }

    /**
     * Runs a short pcm_24000 test synthesis (uses credits).
     * ONLY on success is the active profile marked validated for its chosen model.
     * Blocked while a live session is active.
     */
    fun runTestSynthesisAndValidate() {
        if (_studioState.value.isLiveSessionActive) {
            _studioState.update { it.copy(statusMessage = "Test synthesis is disabled while a live voice session is active.") }
            return
        }
        val repo = configRepo ?: return
        val key = repo.getApiKeyInMemory() ?: run {
            _studioState.update { it.copy(statusMessage = "Save your ElevenLabs API key first.") }
            return
        }
        val active = repo.currentConfig().activeProfile() ?: run {
            _studioState.update { it.copy(statusMessage = "Add and select a profile first.") }
            return
        }
        stopPreviewPlayback()
        val token = activePreviewToken.incrementAndGet()
        scope.launch {
            _studioState.update {
                it.copy(
                    isValidatingVoice = true,
                    isPreviewPlaying = true,
                    statusMessage = "Synthesizing short test clip (uses credits)..."
                )
            }
            apiClient.synthesizeTestPcm24k(
                apiKey = key,
                voiceId = active.voiceId,
                modelId = active.modelId,
                settings = active.settings
            ).onSuccess { pcm ->
                if (activePreviewToken.get() != token) return@onSuccess
                repo.markProfileValidated(active.id, active.modelId)
                pushRouterConfig("voice_validated")
                _studioState.update {
                    it.copy(
                        isValidatingVoice = false,
                        statusMessage = "Voice validated for ${active.modelId}. Playing test clip..."
                    )
                }
                publishState(bannerError = null, updateBanner = true)
                playPreviewPcm24k(pcm, token)
            }.onFailure { err ->
                val mapped = (err as? ElevenLabsApiException)?.error
                    ?: ElevenLabsErrorMapper.fromThrowable(err, key)
                _studioState.update {
                    it.copy(
                        isValidatingVoice = false,
                        isPreviewPlaying = false,
                        statusMessage = mapped.userMessage
                    )
                }
                publishState(bannerError = mapped, updateBanner = true)
            }
        }
    }

    fun stopPreviewPlayback() {
        activePreviewToken.incrementAndGet()
        runCatching {
            activeMediaPlayer?.stop()
            activeMediaPlayer?.release()
        }
        activeMediaPlayer = null
        runCatching {
            activePreviewTrack?.pause()
            activePreviewTrack?.flush()
            activePreviewTrack?.stop()
            activePreviewTrack?.release()
        }
        activePreviewTrack = null
        runCatching { activePreviewTempFile?.delete() }
        activePreviewTempFile = null
        _studioState.update { it.copy(isPreviewPlaying = false) }
    }

    private suspend fun playPreviewPcm24k(pcm: ByteArray, token: Long) = withContext(Dispatchers.IO) {
        val alignedLen = pcm.size and 1.inv()
        if (alignedLen < 2 || _studioState.value.isLiveSessionActive) {
            _studioState.update { it.copy(isPreviewPlaying = false) }
            return@withContext
        }
        val minBuf = AudioTrack.getMinBufferSize(
            LiveAudioEngine.OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(LiveAudioEngine.OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf * 2)
                .build()
                .apply { play() }
        }.getOrNull() ?: run {
            _studioState.update { it.copy(isPreviewPlaying = false) }
            return@withContext
        }
        activePreviewTrack = track
        try {
            var off = 0
            while (off < alignedLen && activePreviewToken.get() == token && !_studioState.value.isLiveSessionActive) {
                val len = minOf(4800, alignedLen - off) and 1.inv()
                if (len < 2) break
                val written = track.write(pcm, off, len, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                off += written
            }
            val totalFrames = (alignedLen / 2).toLong()
            val deadline = System.currentTimeMillis() + 8_000L
            while (activePreviewToken.get() == token && System.currentTimeMillis() < deadline) {
                val head = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(totalFrames)
                if (head >= totalFrames) break
                delay(40L)
            }
        } finally {
            if (activePreviewToken.get() == token) {
                stopPreviewPlayback()
            }
        }
    }

    private fun scheduleDrainWatcher(expectedEpoch: Long) {
        drainWatcherJob?.cancel()
        drainWatcherJob = scope.launch {
            val deadline = System.currentTimeMillis() + DRAIN_MAX_WAIT_MS
            while (System.currentTimeMillis() < deadline) {
                val router = audioRouter ?: break
                if (router.currentEpoch() != expectedEpoch) return@launch
                if (router.completeTurnIfDrained(expectedEpoch)) {
                    runPendingTurnComplete(expectedEpoch)
                    return@launch
                }
                delay(DRAIN_POLL_MS)
            }
            // Safety cap so UI never freezes in SPEAKING if a network socket hangs silently.
            audioRouter?.let { router ->
                if (router.currentEpoch() == expectedEpoch) {
                    router.flush("drain_timeout")
                    runPendingTurnComplete(expectedEpoch)
                }
            }
        }
    }

    private fun maybeRunDeferredTurnComplete(readyEpoch: Long) {
        val pending = pendingTurnComplete ?: return
        if (pending.first != readyEpoch) return
        scheduleDrainWatcher(readyEpoch)
    }

    private fun runPendingTurnComplete(expectedEpoch: Long) {
        val callback = synchronized(this) {
            val p = pendingTurnComplete ?: return@synchronized null
            if (p.first != expectedEpoch) return@synchronized null
            pendingTurnComplete = null
            p.second
        }
        callback?.invoke()
    }

    private fun cancelPendingTurnComplete() {
        drainWatcherJob?.cancel()
        drainWatcherJob = null
        synchronized(this) {
            pendingTurnComplete = null
        }
    }

    /**
     * Kotlin `by` delegating GeminiLiveClient.Listener keeping VenomViewModel.kt untouched inside callbacks.
     */
    private class ElevenLabsDelegatingListener(
        private val delegate: GeminiLiveClient.Listener,
        private val isSleepMutedProvider: () -> Boolean,
        private val onSetup: () -> Unit,
        private val onDisconnectedOrError: () -> Unit
    ) : GeminiLiveClient.Listener by delegate {

        override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {
            onSetup()
            delegate.onSetupComplete(sessionId, handshakeLatencyMs)
        }

        override fun onAudioChunkReceived(
            sessionId: Long,
            responseId: String,
            chunkIndex: Int,
            pcmBytes: ByteArray
        ) {
            val router = audioRouter
            if (router == null || (!router.isTurnActive() && router.effectiveConfiguredRoute() == VoiceRoute.GEMINI)) {
                delegate.onAudioChunkReceived(sessionId, responseId, chunkIndex, pcmBytes)
                return
            }
            if (isSleepMutedProvider()) return
            // Bind engine lazily before the first routed chunk reaches the sink.
            bindAudioEngineIfAvailable()
            syncEngineModeFlag()
            router.onGeminiAudioChunk(pcmBytes)
        }

        override fun onOutputTranscription(text: String) {
            val router = audioRouter
            if (router != null && (router.effectiveConfiguredRoute() == VoiceRoute.ELEVEN || router.isTurnActive())) {
                if (!isSleepMutedProvider()) {
                    bindAudioEngineIfAvailable()
                    syncEngineModeFlag()
                    router.onOutputTranscriptionFragment(text)
                }
            }
            delegate.onOutputTranscription(text)
        }

        override fun onGenerationComplete(sessionId: Long, responseId: String?) {
            audioRouter?.onGenerationComplete()
            delegate.onGenerationComplete(sessionId, responseId)
        }

        override fun onTurnComplete(sessionId: Long, responseId: String?) {
            val router = audioRouter
            if (router == null || (!router.isTurnActive() && router.effectiveConfiguredRoute() == VoiceRoute.GEMINI)) {
                delegate.onTurnComplete(sessionId, responseId)
                return
            }
            val shouldWaitForDrain = router.onTurnComplete()
            if (shouldWaitForDrain) {
                val ep = router.currentEpoch()
                synchronized(ElevenLabsRuntime) {
                    pendingTurnComplete = ep to { delegate.onTurnComplete(sessionId, responseId) }
                }
                scheduleDrainWatcher(ep)
            } else {
                // Ensure engine flag syncs back if fallback/config switched route cleanly.
                syncEngineModeFlag()
                delegate.onTurnComplete(sessionId, responseId)
            }
        }

        override fun onInterrupted(sessionId: Long, responseId: String?) {
            delegate.onInterrupted(sessionId, responseId)
        }

        override fun onDisconnected(code: Int, reason: String) {
            onDisconnectedOrError()
            delegate.onDisconnected(code, reason)
        }

        override fun onError(message: String) {
            onDisconnectedOrError()
            delegate.onError(message)
        }
    }
}
