package com.venomai.free.guardian

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class GameCoachState {
    IDLE,
    ACTIVE_WATCHING,
    PAUSED_THERMAL,
    STOPPED
}

data class GameCoachStatus(
    val state: GameCoachState = GameCoachState.IDLE,
    val gameName: String = "",
    val ghostPassThroughEnabled: Boolean = false,
    val lastTempC: Float = 0f,
    val lastFrameSentMs: Long = 0L,
    val framesSentCount: Int = 0,
    val frameIntervalMs: Long = GameCoachVisionEngine.DEFAULT_FRAME_INTERVAL_MS,
    val statusReason: String = "Off (on-demand only)"
)

/**
 * Tool #96: Smart Game Coach Vision Engine (Free Fire, BGMI, COD Mobile, etc.).
 * - On-demand live adaptive video stream (~1.0-1.5 FPS) for zero heat/lag.
 * - Auto-pause at 42°C thermal guard with calm alert.
 * - 1-tap Ghost Pass-Through toggle so floating HUD never eats fire/aim touches.
 * - Ultra-short 1-line tactical callout prompt rules.
 */
object GameCoachVisionEngine {
    const val THERMAL_PAUSE_TEMP_C = 42.0f
    const val THERMAL_RESUME_TEMP_C = 39.5f
    const val DEFAULT_FRAME_INTERVAL_MS = 850L // ~1.17 FPS adaptive smooth stream
    const val TARGET_MAX_DIMENSION_PX = 640
    const val TARGET_JPEG_QUALITY = 55

    private val _statusFlow = MutableStateFlow(GameCoachStatus())
    val statusFlow: StateFlow<GameCoachStatus> = _statusFlow.asStateFlow()

    fun startWatching(
        gameName: String = "Gameplay",
        enableGhostTouch: Boolean = true,
        currentTempC: Float = 0f
    ): GameCoachStatus {
        if (currentTempC >= THERMAL_PAUSE_TEMP_C) {
            val paused = GameCoachStatus(
                state = GameCoachState.PAUSED_THERMAL,
                gameName = gameName.ifBlank { "Gameplay" },
                ghostPassThroughEnabled = enableGhostTouch,
                lastTempC = currentTempC,
                statusReason = "Auto-paused: phone temp ${"%.1f".format(currentTempC)}°C >= 42°C"
            )
            _statusFlow.value = paused
            return paused
        }
        val active = GameCoachStatus(
            state = GameCoachState.ACTIVE_WATCHING,
            gameName = gameName.ifBlank { "Gameplay" },
            ghostPassThroughEnabled = enableGhostTouch,
            lastTempC = currentTempC,
            statusReason = "Watching live (~1.2 FPS adaptive)"
        )
        _statusFlow.value = active
        return active
    }

    fun stopWatching(reason: String = "Stopped by user"): GameCoachStatus {
        val stopped = _statusFlow.value.copy(
            state = GameCoachState.STOPPED,
            ghostPassThroughEnabled = false,
            statusReason = reason
        )
        _statusFlow.value = stopped
        return stopped
    }

    fun setGhostPassThrough(enabled: Boolean): GameCoachStatus {
        val updated = _statusFlow.value.copy(ghostPassThroughEnabled = enabled)
        _statusFlow.value = updated
        return updated
    }

    /**
     * Checks thermal guard and adaptive frame interval before encoding/sending a frame.
     * Returns true ONLY if a frame should be sent right now.
     */
    fun shouldSendFrameNow(nowMs: Long, currentTempC: Float): Boolean {
        val cur = _statusFlow.value
        if (cur.state != GameCoachState.ACTIVE_WATCHING) return false
        if (currentTempC >= THERMAL_PAUSE_TEMP_C) {
            _statusFlow.value = cur.copy(
                state = GameCoachState.PAUSED_THERMAL,
                lastTempC = currentTempC,
                statusReason = "Auto-paused: phone temp ${"%.1f".format(currentTempC)}°C >= 42°C"
            )
            return false
        }
        if (nowMs - cur.lastFrameSentMs < cur.frameIntervalMs) return false
        _statusFlow.value = cur.copy(
            lastTempC = currentTempC,
            lastFrameSentMs = nowMs,
            framesSentCount = cur.framesSentCount + 1
        )
        return true
    }

    fun checkThermalResumeAllowed(currentTempC: Float): Boolean {
        return currentTempC <= THERMAL_RESUME_TEMP_C
    }

    fun buildTacticalPrompt(gameName: String, userQuestion: String = ""): String {
        val g = gameName.ifBlank { "this mobile game" }
        val q = userQuestion.trim()
        return if (q.isBlank()) {
            "Game Coach mode ($g): Give ONE ultra-short tactical callout line only (zone/HP/ammo/cover/enemy/loot). Max 12 words."
        } else {
            "Game Coach mode ($g): User asked '$q'. Reply in ONE ultra-short tactical line (max 12 words, Hinglish/Hindi matching user)."
        }
    }
}
