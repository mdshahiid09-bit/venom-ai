package com.venomai.free.automation

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PomodoroState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val phase: String = "IDLE", // IDLE, FOCUS, BREAK, DONE
    val remainingSeconds: Int = 25 * 60,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val taskLabel: String = "",
    val completedSessions: Int = 0,
    val completionSeq: Int = 0,
    val completionMessage: String = "",
    val lastCompletionSpokenByLive: Boolean = false
)

data class ScheduledVoiceReminder(
    val id: String,
    val message: String,
    val triggerAtMs: Long,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class SavedSummaryDoc(
    val title: String,
    val filePath: String,
    val savedAtMs: Long = System.currentTimeMillis()
)

/**
 * Powers Phase 3 Productivity tools:
 * - Real Focus Pomodoro Coach timer with Gemini Live voice transitions
 * - Smart Voice Scheduled Reminders (Gemini Live voice only, zero local TTS)
 * - Local Markdown/Text Summary Doc saver
 */
object ProductivityToolsEngine {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pomodoroJob: Job? = null
    private val reminderJobs = mutableMapOf<String, Job>()

    @Volatile private var voiceCallback: ((String, Boolean) -> Boolean)? = null
    @Volatile var defaultFocusMinutes: Int = 25
    @Volatile var defaultBreakMinutes: Int = 5
    @Volatile var alwaysGeminiVoice: Boolean = true
    @Volatile var briefingIncludeCalendar: Boolean = true
    @Volatile var briefingIncludeBatteryThermal: Boolean = true
    @Volatile var briefingIncludeNetwork: Boolean = true

    private val _pomodoroState = MutableStateFlow(PomodoroState())
    val pomodoroState: StateFlow<PomodoroState> = _pomodoroState.asStateFlow()

    private val _reminders = MutableStateFlow<List<ScheduledVoiceReminder>>(emptyList())
    val reminders: StateFlow<List<ScheduledVoiceReminder>> = _reminders.asStateFlow()

    private val _savedDocs = MutableStateFlow<List<SavedSummaryDoc>>(emptyList())
    val savedDocs: StateFlow<List<SavedSummaryDoc>> = _savedDocs.asStateFlow()

    fun registerVoiceCallback(cb: (directive: String, allowIdleVoice: Boolean) -> Boolean) {
        voiceCallback = cb
    }

    fun clearVoiceCallback() {
        voiceCallback = null
    }

    fun updateConfig(
        focusMinutes: Int,
        breakMinutes: Int,
        alwaysVoice: Boolean,
        includeCalendar: Boolean,
        includeBatteryThermal: Boolean,
        includeNetwork: Boolean
    ) {
        defaultFocusMinutes = focusMinutes.coerceIn(5, 90)
        defaultBreakMinutes = breakMinutes.coerceIn(1, 30)
        alwaysGeminiVoice = alwaysVoice
        briefingIncludeCalendar = includeCalendar
        briefingIncludeBatteryThermal = includeBatteryThermal
        briefingIncludeNetwork = includeNetwork
        if (!_pomodoroState.value.isRunning && !_pomodoroState.value.isPaused) {
            _pomodoroState.value = _pomodoroState.value.copy(
                focusMinutes = defaultFocusMinutes,
                breakMinutes = defaultBreakMinutes,
                remainingSeconds = defaultFocusMinutes * 60
            )
        }
    }

    fun startPomodoro(
        focusMin: Int = defaultFocusMinutes,
        breakMin: Int = defaultBreakMinutes,
        taskLabel: String = ""
    ): PomodoroState {
        pomodoroJob?.cancel()
        val safeFocus = focusMin.coerceIn(1, 120)
        val safeBreak = breakMin.coerceIn(1, 45)
        val initial = PomodoroState(
            isRunning = true,
            isPaused = false,
            phase = "FOCUS",
            remainingSeconds = safeFocus * 60,
            focusMinutes = safeFocus,
            breakMinutes = safeBreak,
            taskLabel = taskLabel.trim(),
            completedSessions = _pomodoroState.value.completedSessions
        )
        _pomodoroState.value = initial
        launchPomodoroTicker()
        return initial
    }

    fun pausePomodoro(): PomodoroState {
        pomodoroJob?.cancel()
        val cur = _pomodoroState.value
        if (cur.phase == "IDLE" || cur.phase == "DONE" || (!cur.isRunning && !cur.isPaused)) {
            return cur
        }
        val updated = cur.copy(isRunning = false, isPaused = true)
        _pomodoroState.value = updated
        return updated
    }

    fun resumePomodoro(): PomodoroState {
        val cur = _pomodoroState.value
        if (!cur.isPaused || cur.phase == "IDLE" || cur.phase == "DONE" || cur.remainingSeconds <= 0) {
            return cur
        }
        val updated = cur.copy(isRunning = true, isPaused = false)
        _pomodoroState.value = updated
        launchPomodoroTicker()
        return updated
    }

    fun stopPomodoro(): PomodoroState {
        pomodoroJob?.cancel()
        val updated = PomodoroState(
            isRunning = false,
            isPaused = false,
            phase = "IDLE",
            remainingSeconds = defaultFocusMinutes * 60,
            focusMinutes = defaultFocusMinutes,
            breakMinutes = defaultBreakMinutes,
            taskLabel = "",
            completedSessions = _pomodoroState.value.completedSessions,
            completionSeq = _pomodoroState.value.completionSeq
        )
        _pomodoroState.value = updated
        return updated
    }

    private fun launchPomodoroTicker() {
        pomodoroJob?.cancel()
        pomodoroJob = engineScope.launch {
            while (true) {
                delay(1_000L)
                val cur = _pomodoroState.value
                if (!cur.isRunning) break
                val nextSec = cur.remainingSeconds - 1
                if (nextSec > 0) {
                    _pomodoroState.value = cur.copy(remainingSeconds = nextSec)
                } else {
                    if (cur.phase == "FOCUS") {
                        val sessions = cur.completedSessions + 1
                        val taskNote = if (cur.taskLabel.isNotBlank()) " on '${cur.taskLabel}'" else ""
                        val greeting = PomodoroOverlayMath.COMPLETION_MESSAGE
                        val spokenByLive = runCatching {
                            voiceCallback?.invoke(
                                "[POMODORO FOCUS COMPLETE]: User finished a ${cur.focusMinutes}-minute focus session$taskNote (Session #$sessions)! Speak this short natural greeting warmly (NO markdown): '$greeting'",
                                alwaysGeminiVoice
                            ) == true
                        }.getOrDefault(false)
                        _pomodoroState.value = cur.copy(
                            isRunning = false,
                            isPaused = false,
                            phase = "DONE",
                            remainingSeconds = 0,
                            completedSessions = sessions,
                            completionSeq = cur.completionSeq + 1,
                            completionMessage = greeting,
                            lastCompletionSpokenByLive = spokenByLive
                        )
                        break
                    } else {
                        _pomodoroState.value = cur.copy(
                            isRunning = false,
                            isPaused = false,
                            phase = "IDLE",
                            remainingSeconds = cur.focusMinutes * 60
                        )
                        runCatching {
                            voiceCallback?.invoke(
                                "[POMODORO BREAK FINISHED]: The ${cur.breakMinutes}-minute break is over! Speak 1 short, motivating Hinglish sentence asking if they are ready to start the next focus session.",
                                alwaysGeminiVoice
                            )
                        }
                        break
                    }
                }
            }
        }
    }

    fun scheduleVoiceReminder(message: String, delaySeconds: Long): ScheduledVoiceReminder {
        val safeDelaySec = delaySeconds.coerceIn(5L, 24 * 3600L)
        val id = UUID.randomUUID().toString().take(8)
        val triggerAt = System.currentTimeMillis() + safeDelaySec * 1000L
        val item = ScheduledVoiceReminder(id = id, message = message.trim(), triggerAtMs = triggerAt)
        _reminders.value = (_reminders.value + item).sortedBy { it.triggerAtMs }

        val job = engineScope.launch {
            delay(safeDelaySec * 1000L)
            _reminders.value = _reminders.value.filterNot { it.id == id }
            reminderJobs.remove(id)
            runCatching {
                voiceCallback?.invoke(
                    "[SCHEDULED VOICE REMINDER DUE RIGHT NOW]: Remind the user clearly and warmly in 1-2 short Hinglish sentences about: '${item.message}'.",
                    alwaysGeminiVoice
                )
            }
        }
        reminderJobs[id] = job
        return item
    }

    fun cancelReminder(id: String): Boolean {
        val job = reminderJobs.remove(id)
        job?.cancel()
        val before = _reminders.value.size
        _reminders.value = _reminders.value.filterNot { it.id == id }
        return _reminders.value.size < before || job != null
    }

    fun saveSummaryDocument(
        context: Context,
        title: String,
        content: String,
        format: String = "md"
    ): Result<SavedSummaryDoc> {
        return runCatching {
            val ext = if (format.equals("txt", ignoreCase = true)) "txt" else "md"
            val safeSlug = title.trim()
                .replace(Regex("[^A-Za-z0-9_\\- ]"), "")
                .replace(Regex("\\s+"), "_")
                .take(42)
                .ifBlank { "Venom_Summary" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.ENGLISH).format(Date())
            val fileName = "${safeSlug}_$stamp.$ext"

            val publicDocs = runCatching {
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "VenomAI_Summaries").apply {
                    if (!exists()) mkdirs()
                }
            }.getOrNull()
            val targetDir = if (publicDocs != null && publicDocs.exists() && publicDocs.canWrite()) {
                publicDocs
            } else {
                File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir, "VenomAI_Summaries").apply {
                    if (!exists()) mkdirs()
                }
            }

            val outFile = File(targetDir, fileName)
            val header = if (ext == "md") {
                "# ${title.trim().ifBlank { "Venom AI Summary" }}\n\n_Saved: ${SimpleDateFormat("EEE, d MMM yyyy h:mm a", Locale.ENGLISH).format(Date())}_\n\n"
            } else {
                "${title.trim().ifBlank { "Venom AI Summary" }}\nSaved: ${SimpleDateFormat("EEE, d MMM yyyy h:mm a", Locale.ENGLISH).format(Date())}\n\n"
            }
            outFile.writeText(header + content.trim() + "\n")

            val doc = SavedSummaryDoc(title = title.trim().ifBlank { fileName }, filePath = outFile.absolutePath)
            _savedDocs.value = (listOf(doc) + _savedDocs.value).take(10)
            doc
        }
    }

    fun formatCountdown(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        val m = s / 60
        val r = s % 60
        return String.format(Locale.ENGLISH, "%02d:%02d", m, r)
    }
}
