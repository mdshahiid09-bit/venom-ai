package com.venomai.free.data.wakeword

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DebugStageState {
    PENDING,
    ACTIVE,
    OK,
    FAIL
}

data class DebugStageEntry(
    val id: String,
    val title: String,
    val state: DebugStageState = DebugStageState.PENDING,
    val detail: String = "Not checked yet",
    val updatedAt: String = ""
)

data class WakeWordDebugSnapshot(
    val engineStatus: String = "STOPPED",
    val stages: List<DebugStageEntry> = defaultStages(),
    val voskResults: List<String> = emptyList(),
    val logs: List<String> = emptyList(),
    val aiTestRunning: Boolean = false,
    val aiTestResult: String = ""
) {
    companion object {
        fun defaultStages(): List<DebugStageEntry> = listOf(
            DebugStageEntry("S1", "Service onCreate & Foreground"),
            DebugStageEntry("S2", "RECORD_AUDIO & POST_NOTIFICATIONS"),
            DebugStageEntry("S3", "Overlay Permission (canDrawOverlays)"),
            DebugStageEntry("S4", "Vosk Model Unpacked & Recognizer Built"),
            DebugStageEntry("S5", "Vosk SpeechService Listening"),
            DebugStageEntry("S6", "Wake Word Detected ('Hey Venom')"),
            DebugStageEntry("S7", "Wake Engine Stopped & Mic Released"),
            DebugStageEntry("S8", "Overlay Bottom Sheet addView"),
            DebugStageEntry("S9", "TTS Init & 'Haan, boliye?' Spoken"),
            DebugStageEntry("S10", "SpeechRecognizer Started & Result"),
            DebugStageEntry("S11", "Gemini Real API Request & Reply"),
            DebugStageEntry("S12", "Reply Spoken & Wake Engine Resumed")
        )
    }
}

object WakeWordDebugTracker {
    private const val TAG = "VenomWake"
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _snapshot = MutableStateFlow(WakeWordDebugSnapshot())
    val snapshot: StateFlow<WakeWordDebugSnapshot> = _snapshot.asStateFlow()

    private fun nowStr(): String = timeFmt.format(Date())

    fun log(stageId: String, message: String, isError: Boolean = false) {
        val ts = nowStr()
        val line = "$ts [$stageId] $message"
        if (isError) {
            Log.e(TAG, "[$stageId] $message")
        } else {
            Log.d(TAG, "[$stageId] $message")
        }
        _snapshot.update { cur ->
            cur.copy(logs = (listOf(line) + cur.logs).take(40))
        }
    }

    fun updateStage(
        stageId: String,
        state: DebugStageState,
        detail: String
    ) {
        val ts = nowStr()
        log(stageId, "$state: $detail", isError = (state == DebugStageState.FAIL))
        _snapshot.update { cur ->
            val updated = cur.stages.map { entry ->
                if (entry.id == stageId) {
                    entry.copy(state = state, detail = detail, updatedAt = ts)
                } else {
                    entry
                }
            }
            cur.copy(stages = updated)
        }
    }

    fun setEngineStatus(status: String) {
        log("ENGINE", "Status -> $status", isError = status.startsWith("ERROR"))
        _snapshot.update { it.copy(engineStatus = status) }
    }

    fun recordVoskResult(text: String, confidence: Float, triggered: Boolean) {
        val ts = nowStr()
        val line = "$ts '${text}' (conf=${String.format(Locale.US, "%.2f", confidence)})" +
            if (triggered) " -> TRIGGERED" else " -> ignored"
        Log.d(TAG, "[VOSK_RESULT] $line")
        _snapshot.update { cur ->
            cur.copy(voskResults = (listOf(line) + cur.voskResults).take(20))
        }
    }

    fun setAiTestState(running: Boolean, result: String) {
        _snapshot.update { it.copy(aiTestRunning = running, aiTestResult = result) }
    }

    fun clearLogs() {
        _snapshot.update { it.copy(logs = emptyList(), voskResults = emptyList()) }
    }
}
