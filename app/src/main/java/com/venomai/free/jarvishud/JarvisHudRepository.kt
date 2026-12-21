package com.venomai.free.jarvishud

import android.content.Context
import android.content.SharedPreferences
import com.venomai.free.data.model.ExactLocationCardState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persistent preferences & live reactive data bus backing BOTH the floating JARVIS HUD
 * (reference image 1) and the 2x3 Holographic Component Grid (reference image 2).
 * Holds zero hardcoded fake/demo payloads.
 */
object JarvisHudRepository {

    private const val PREFS_NAME = "venom_jarvis_hud_prefs"
    private const val KEY_CONFIG_JSON = "hud_config_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _configFlow = MutableStateFlow(JarvisHudConfig())
    val configFlow: StateFlow<JarvisHudConfig> = _configFlow.asStateFlow()

    private val _activeCardFlow = MutableStateFlow<JarvisHudCardData?>(null)
    val activeCardFlow: StateFlow<JarvisHudCardData?> = _activeCardFlow.asStateFlow()

    private val _webIntelFlow = MutableStateFlow<JarvisHudCardData?>(null)
    val webIntelFlow: StateFlow<JarvisHudCardData?> = _webIntelFlow.asStateFlow()

    private val _telemetryFlow = MutableStateFlow(JarvisTelemetrySnapshot())
    val telemetryFlow: StateFlow<JarvisTelemetrySnapshot> = _telemetryFlow.asStateFlow()

    private val _weatherFlow = MutableStateFlow(JarvisWeatherSnapshot())
    val weatherFlow: StateFlow<JarvisWeatherSnapshot> = _weatherFlow.asStateFlow()

    private val _locationFlow = MutableStateFlow<ExactLocationCardState?>(null)
    val locationFlow: StateFlow<ExactLocationCardState?> = _locationFlow.asStateFlow()

    private val _commFlow = MutableStateFlow(JarvisCommSnapshot())
    val commFlow: StateFlow<JarvisCommSnapshot> = _commFlow.asStateFlow()

    private val _missionStepsFlow = MutableStateFlow<List<JarvisMissionStep>>(emptyList())
    val missionStepsFlow: StateFlow<List<JarvisMissionStep>> = _missionStepsFlow.asStateFlow()

    private val _assistantPhaseFlow = MutableStateFlow(JarvisAssistantPhase.IDLE)
    val assistantPhaseFlow: StateFlow<JarvisAssistantPhase> = _assistantPhaseFlow.asStateFlow()

    /** Active context spotlight panel inside FULL_SCREEN_JARVIS (null = auto-selected). */
    private val _spotlightOverrideFlow = MutableStateFlow<JarvisHudCardType?>(null)
    val spotlightOverrideFlow: StateFlow<JarvisHudCardType?> = _spotlightOverrideFlow.asStateFlow()

    fun setSpotlightOverride(type: JarvisHudCardType?) {
        _spotlightOverrideFlow.value = type
    }

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            val raw = sp.getString(KEY_CONFIG_JSON, null)
            if (!raw.isNullOrBlank()) {
                runCatching { json.decodeFromString<JarvisHudConfig>(raw) }
                    .onSuccess { decoded ->
                        val migrated = if (decoded.configVersion < JarvisHudConfig.CURRENT_CONFIG_VERSION) {
                            decoded.copy(
                                configVersion = JarvisHudConfig.CURRENT_CONFIG_VERSION,
                                displayMode = JarvisHudDisplayMode.CORNER_HUD,
                                autoFadeSeconds = 0,
                                glassOpacity = decoded.glassOpacity.coerceAtLeast(0.88f)
                            ).also { fixed ->
                                runCatching { sp.edit().putString(KEY_CONFIG_JSON, json.encodeToString(fixed)).apply() }
                            }
                        } else {
                            decoded
                        }
                        _configFlow.value = migrated
                    }
            }
        }
    }

    fun updateConfig(transform: (JarvisHudConfig) -> JarvisHudConfig) {
        val next = transform(_configFlow.value).let { cfg ->
            cfg.copy(
                configVersion = JarvisHudConfig.CURRENT_CONFIG_VERSION,
                glassOpacity = cfg.glassOpacity.coerceIn(0.65f, 0.96f),
                cardScale = cfg.cardScale.coerceIn(0.85f, 1.15f),
                autoFadeSeconds = if (cfg.autoFadeSeconds <= 0) 0 else cfg.autoFadeSeconds.coerceIn(4, 25)
            )
        }
        _configFlow.value = next
        runCatching {
            prefs?.edit()?.putString(KEY_CONFIG_JSON, json.encodeToString(next))?.apply()
        }
    }

    fun setEnabled(enabled: Boolean) {
        updateConfig { it.copy(hudEnabled = enabled) }
        if (!enabled) {
            JarvisHudOverlayController.dismiss("disabled_by_toggle")
        }
    }

    fun resetDefaults() {
        updateConfig { JarvisHudConfig() }
    }

    fun setActiveCard(card: JarvisHudCardData?) {
        _activeCardFlow.value = card
    }

    fun setWebIntel(card: JarvisHudCardData?) {
        if (card != null) _webIntelFlow.value = card
    }

    fun setTelemetry(snapshot: JarvisTelemetrySnapshot) {
        _telemetryFlow.value = snapshot
    }

    fun setWeather(snapshot: JarvisWeatherSnapshot) {
        _weatherFlow.value = snapshot
    }

    fun setLocation(card: ExactLocationCardState?) {
        if (card != null) _locationFlow.value = card
    }

    fun setComm(snapshot: JarvisCommSnapshot) {
        _commFlow.value = snapshot
    }

    fun setAssistantPhase(phase: JarvisAssistantPhase) {
        _assistantPhaseFlow.value = phase
    }

    fun recordMissionStepStarted(stepId: String, rawToolName: String) {
        val label = JarvisHudCardClassifier.humanizeToolName(rawToolName)
        val cur = _missionStepsFlow.value.toMutableList()
        // Keep last 2 completed + current active so the tactical list stays sleek (matches Ref Image 2)
        cur.removeAll { it.id == stepId }
        cur.add(JarvisMissionStep(id = stepId, label = label, state = JarvisMissionState.ACTIVE, progress = 0.55f))
        _missionStepsFlow.value = cur.takeLast(3)
    }

    fun recordMissionStepFinished(stepId: String, isError: Boolean) {
        _missionStepsFlow.value = _missionStepsFlow.value.map { step ->
            if (step.id == stepId) {
                step.copy(
                    state = if (isError) JarvisMissionState.ERROR else JarvisMissionState.DONE,
                    progress = 1f
                )
            } else {
                step
            }
        }
    }

    fun clearMissionSteps() {
        _missionStepsFlow.value = emptyList()
    }

    fun togglePinActiveCard() {
        val cur = _activeCardFlow.value ?: return
        _activeCardFlow.value = cur.copy(isPinned = !cur.isPinned)
    }

    /** Read-only mini list view of the active Task Queue for floating HUD display. */
    val taskQueueSummaryFlow: StateFlow<com.venomai.free.data.queue.TaskQueueRecord?>
        get() = com.venomai.free.data.queue.TaskQueueEngine.queueFlow
}
