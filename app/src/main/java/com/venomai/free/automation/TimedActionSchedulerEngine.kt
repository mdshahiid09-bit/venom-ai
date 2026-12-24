package com.venomai.free.automation

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import com.venomai.free.data.tools.ToolExecutionResult
import com.venomai.free.service.MultiActionForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

data class TimedChainStep(
    val toolName: String,
    val args: JsonObject = buildJsonObject {},
    val delayBeforeSeconds: Int = 0,
    val label: String = toolName,
    val delayBeforeMs: Long = delayBeforeSeconds.coerceAtLeast(0) * 1000L
)

/**
 * Pure-JVM monotonic-clock barrier that prevents follow-up tool calls (e.g. `set_torch(true)`)
 * from firing immediately when Gemini Live emits raw sequential/parallel calls for a delayed
 * utterance like "Calculator kholo, phir 5 second baad flashlight on karo".
 */
class PendingUtteranceDelayGuard(
    private val monotonicClockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val logger: (String) -> Unit = {}
) {
    private val lock = Any()
    private var armedDelayMs: Long = 0L
    private var targetReadyAtMs: Long = 0L
    private var armedAtMs: Long = 0L
    private var armedUtterance: String = ""

    fun clear() {
        synchronized(lock) {
            armedDelayMs = 0L
            targetReadyAtMs = 0L
            armedAtMs = 0L
            armedUtterance = ""
        }
    }

    fun hasPendingFor(toolName: String): Boolean {
        val norm = toolName.trim().lowercase()
        if (norm == "task_agent_gateway" || norm == "cancel_command_chain") return false
        synchronized(lock) {
            if (targetReadyAtMs <= 0L) return false
            val now = monotonicClockMs()
            if (now - armedAtMs > armedDelayMs + MAX_STALE_WINDOW_MS) {
                clearLocked()
                return false
            }
            return now < targetReadyAtMs
        }
    }

    fun armAfterFirstStep(rawUtterance: String?, firstToolName: String): Long {
        val tool = firstToolName.trim().lowercase()
        if (tool == "task_agent_gateway" || tool == "cancel_command_chain" || tool == "proactive_screen_companion") {
            clear()
            return 0L
        }
        val parsedDelayMs = TimedActionSchedulerEngine.parseUtteranceDelayMs(rawUtterance)
        if (parsedDelayMs <= 0L) return 0L
        synchronized(lock) {
            val now = monotonicClockMs()
            armedDelayMs = parsedDelayMs
            armedAtMs = now
            targetReadyAtMs = now + parsedDelayMs
            armedUtterance = rawUtterance?.trim().orEmpty()
            logger("ARMED delayGuard tool='$firstToolName' parsedDelayMs=$parsedDelayMs armedAtMonotonicMs=$now targetReadyAtMs=$targetReadyAtMs")
        }
        return parsedDelayMs
    }

    suspend fun awaitIfPending(
        toolName: String,
        rawUtterance: String? = null,
        delayFn: suspend (Long) -> Unit = { ms -> delay(ms) }
    ): Long {
        val tool = toolName.trim().lowercase()
        if (tool == "task_agent_gateway" || tool == "cancel_command_chain") {
            clear()
            return 0L
        }
        val (waitTargetMs, parsedDelayMs) = synchronized(lock) {
            val now = monotonicClockMs()
            if (targetReadyAtMs <= 0L) return@synchronized (0L to 0L)
            if (now - armedAtMs > armedDelayMs + MAX_STALE_WINDOW_MS) {
                logger("EXPIRED stale delayGuard for tool='$toolName' (age=${now - armedAtMs}ms)")
                clearLocked()
                return@synchronized (0L to 0L)
            }
            // If user moved on to a completely different delayed utterance, don't mix timers
            val incoming = rawUtterance?.trim().orEmpty()
            if (incoming.isNotEmpty() && armedUtterance.isNotEmpty() &&
                !incoming.equals(armedUtterance, ignoreCase = true) &&
                TimedActionSchedulerEngine.parseUtteranceDelayMs(incoming) == 0L &&
                now - armedAtMs > armedDelayMs + 5_000L
            ) {
                clearLocked()
                return@synchronized (0L to 0L)
            }
            targetReadyAtMs to armedDelayMs
        }
        if (waitTargetMs <= 0L) return 0L

        val waitStartMs = monotonicClockMs()
        var remaining = (waitTargetMs - waitStartMs).coerceAtLeast(0L)
        logger("WAIT_START tool='$toolName' parsedDelayMs=$parsedDelayMs startMonotonicMs=$waitStartMs remainingMs=$remaining")
        while (remaining > 0L) {
            delayFn(remaining)
            remaining = (waitTargetMs - monotonicClockMs()).coerceAtLeast(0L)
        }
        val waitEndMs = monotonicClockMs()
        val elapsedSinceArmMs = synchronized(lock) {
            val e = (waitEndMs - armedAtMs).coerceAtLeast(0L)
            clearLocked()
            e
        }
        val waitedMs = (waitEndMs - waitStartMs).coerceAtLeast(0L)
        logger("WAIT_END tool='$toolName' endMonotonicMs=$waitEndMs waitedMs=$waitedMs elapsedSinceStep1Ms=$elapsedSinceArmMs")
        return waitedMs
    }

    private fun clearLocked() {
        armedDelayMs = 0L
        targetReadyAtMs = 0L
        armedAtMs = 0L
        armedUtterance = ""
    }

    companion object {
        const val MAX_STALE_WINDOW_MS = 30_000L
    }
}

/**
 * 100% Real Precision Timed Voice Wake-Up & Long Multi-Step Chained Command Engine.
 *
 * - Executes multi-step user commands in EXACT chronological order (preserving delays like
 *   "YouTube Hindi song -> Instagram -> 10s baad flashlight ON -> 15s baad flashlight OFF").
 * - Runs silently in background via MultiActionForegroundService with live step progress
 *   notification & Cancel button, delivering 1 crisp honest summary at the end.
 * - Precision second-level voice wake-up / countdown notify:
 *   * If Gemini Live session is active -> triggers guaranteed Live speech immediately.
 *   * If app is backgrounded or screen is OFF -> plays wake-up chime + high-priority
 *     notification while holding a bounded partial WakeLock (zero Android local TTS).
 */
object TimedActionSchedulerEngine {

    private const val TAG = "TimedActionEngine"
    private const val WAKEUP_CHANNEL_ID = "venom_timed_wakeup_channel"
    private const val MAX_INLINE_GUARD_DELAY_MS = 600_000L
    private val notifSeq = AtomicInteger(5200)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = CopyOnWriteArrayList<Job>()

    val pendingDelayGuard = PendingUtteranceDelayGuard(
        monotonicClockMs = { System.nanoTime() / 1_000_000L },
        logger = { msg -> logInfo(msg) }
    )

    private val DELAY_CUE_NUMBER_UNIT_REGEX = Regex(
        """(?:\b(?:phir|then|after|wait|in|ruk\s*ke|ruk\s*kar|ruko)\s+(?:for\s+)?(\d+|ek|one|do|two|teen|three|char|four|paanch|panch|five|chhe|six|saat|seven|aath|eight|nau|nine|das|ten|pandrah|fifteen)\s*(seconds?|secs?|sec|s|minutes?|mins?|min|m|सेकंड|मिनट)(?:\s*(?:baad|bad|later|ke\s*baad|बाद|के\s*बाद))?|\b(\d+|ek|one|do|two|teen|three|char|four|paanch|panch|five|chhe|six|saat|seven|aath|eight|nau|nine|das|ten|pandrah|fifteen)\s*(seconds?|secs?|sec|s|minutes?|mins?|min|m|सेकंड|मिनट)\s*(?:baad|bad|later|ke\s*baad|बाद|के\s*बाद))""",
        RegexOption.IGNORE_CASE
    )

    private val WORD_NUMBERS = mapOf(
        "ek" to 1, "one" to 1,
        "do" to 2, "two" to 2,
        "teen" to 3, "three" to 3,
        "char" to 4, "four" to 4,
        "paanch" to 5, "panch" to 5, "five" to 5,
        "chhe" to 6, "six" to 6,
        "saat" to 7, "seven" to 7,
        "aath" to 8, "eight" to 8,
        "nau" to 9, "nine" to 9,
        "das" to 10, "ten" to 10,
        "pandrah" to 15, "fifteen" to 15
    )

    private fun logInfo(msg: String) {
        runCatching { android.util.Log.i(TAG, msg) }
    }

    /**
     * Parses explicit English/Hinglish/Devanagari delay durations from a user utterance
     * (e.g. "Calculator kholo, phir 5 second baad flashlight on karo" -> 5000L ms).
     * Returns 0L when no delayed follow-up instruction is present.
     */
    fun parseUtteranceDelayMs(rawUtterance: String?): Long {
        if (rawUtterance.isNullOrBlank()) return 0L
        val match = DELAY_CUE_NUMBER_UNIT_REGEX.find(rawUtterance) ?: return 0L
        val numToken = (match.groupValues[1].ifBlank { match.groupValues[3] }).trim().lowercase()
        val unitToken = (match.groupValues[2].ifBlank { match.groupValues[4] }).trim().lowercase()
        val value = numToken.toLongOrNull() ?: WORD_NUMBERS[numToken]?.toLong() ?: return 0L
        if (value <= 0L) return 0L
        val multiplierMs = when {
            unitToken.startsWith("min") || unitToken == "m" || unitToken == "मिनट" -> 60_000L
            else -> 1_000L
        }
        return (value * multiplierMs).coerceIn(1_000L, MAX_INLINE_GUARD_DELAY_MS)
    }

    @Volatile
    private var liveAnnouncer: ((String) -> Boolean)? = null

    @Volatile
    private var stepToolExecutor: (suspend (String, JsonObject) -> ToolExecutionResult)? = null

    fun registerCallbacks(
        onLiveAnnounce: (String) -> Boolean,
        onExecuteStepTool: suspend (String, JsonObject) -> ToolExecutionResult
    ) {
        liveAnnouncer = onLiveAnnounce
        stepToolExecutor = onExecuteStepTool
    }

    fun cancelAll(context: Context): Int {
        var cancelled = 0
        val snapshot = activeJobs.toList()
        snapshot.forEach { job ->
            if (job.isActive) {
                job.cancel()
                cancelled++
            }
        }
        activeJobs.clear()
        MultiActionForegroundService.stop(context.applicationContext)
        return cancelled
    }

    fun scheduleVoiceWakeup(
        context: Context,
        delaySeconds: Int,
        message: String
    ): ToolExecutionResult {
        val safeDelay = delaySeconds.coerceIn(1, 86_400)
        val cleanMsg = message.trim().ifBlank { "Uth jao! Aapka timer complete ho gaya hai." }
        val appCtx = context.applicationContext

        MultiActionForegroundService.onCancelRequestedCallback = { cancelAll(appCtx) }
        MultiActionForegroundService.updateProgress(
            appCtx,
            1,
            1,
            "Timer ${formatDuration(safeDelay)}: $cleanMsg"
        )

        val job = scope.launch {
            val wakeLock = acquireBoundedWakeLock(appCtx, ((safeDelay + 8) * 1000L).coerceAtMost(10 * 60_000L))
            try {
                delay(safeDelay * 1000L)
                deliverWakeupVoiceAndAlert(appCtx, cleanMsg, isWakeupAlert = true)
            } catch (_: CancellationException) {
                // Cancelled cleanly by user
            } finally {
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                cleanupCompletedJobs(appCtx)
            }
        }
        activeJobs.add(job)
        job.invokeOnCompletion { activeJobs.remove(job) }

        return ToolExecutionResult(
            responseText = "WAKEUP_SCHEDULED: Timer set for ${formatDuration(safeDelay)}. I will wake/notify you with voice: '$cleanMsg'.",
            chatNotice = "Timer set (${formatDuration(safeDelay)})"
        )
    }

    fun startTimedCommandChain(
        context: Context,
        title: String,
        stepsJson: String
    ): ToolExecutionResult {
        val steps = parseStepsJson(stepsJson)
        if (steps.isEmpty()) {
            return ToolExecutionResult(
                responseText = "No valid steps found in steps_json. Provide a JSON array of steps with tool, args, delay_seconds, and label.",
                chatNotice = "Invalid command chain",
                isError = true
            )
        }
        val executor = stepToolExecutor
            ?: return ToolExecutionResult(
                responseText = "Command chain engine is not ready yet. Please retry in a moment.",
                chatNotice = "Chain engine not ready",
                isError = true
            )

        val appCtx = context.applicationContext
        val chainTitle = title.trim().ifBlank { "Multi-Step Command Chain" }
        val total = steps.size
        val totalDelaySec = steps.sumOf { it.delayBeforeSeconds.coerceAtLeast(0) }

        MultiActionForegroundService.onCancelRequestedCallback = { cancelAll(appCtx) }
        MultiActionForegroundService.updateProgress(appCtx, 1, total, "Starting $chainTitle...")

        val job = scope.launch {
            val lockDurationMs = ((totalDelaySec + total * 12) * 1000L).coerceIn(20_000L, 10 * 60_000L)
            val wakeLock = acquireBoundedWakeLock(appCtx, lockDurationMs)

            try {
                val (succeeded, failed) = executeChainSteps(
                    steps = steps,
                    executor = executor,
                    delayFn = { ms -> delay(ms) },
                    onProgress = { stepNum, totalSteps, label ->
                        MultiActionForegroundService.updateProgress(appCtx, stepNum, totalSteps, label)
                    },
                    onVoiceAlert = { msg ->
                        deliverWakeupVoiceAndAlert(appCtx, msg, isWakeupAlert = true)
                    }
                )

                val summaryDirective = buildString {
                    append("[MULTI-STEP COMMAND CHAIN COMPLETED]: '$chainTitle' finished. ")
                    append("Succeeded (${succeeded.size}/$total): ${succeeded.joinToString(", ").ifBlank { "none" }}. ")
                    if (failed.isNotEmpty()) {
                        append("Failed (${failed.size}): ${failed.joinToString(", ")}. ")
                    }
                    append("Give ONE crisp, natural, 100% honest spoken summary of what completed and mention any failed step clearly.")
                }
                val fallbackSpeech = if (failed.isEmpty()) {
                    "Saare ${succeeded.size} steps complete ho gaye: ${succeeded.joinToString(", ")}."
                } else {
                    "${succeeded.size} steps complete hue, lekin ${failed.size} fail hue: ${failed.joinToString(", ")}."
                }
                deliverWakeupVoiceAndAlert(
                    context = appCtx,
                    text = fallbackSpeech,
                    liveDirectiveOverride = summaryDirective,
                    isWakeupAlert = false
                )
            } catch (_: CancellationException) {
                // Cancelled cleanly
            } finally {
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                cleanupCompletedJobs(appCtx)
            }
        }
        activeJobs.add(job)
        job.invokeOnCompletion { activeJobs.remove(job) }

        return ToolExecutionResult(
            responseText = "CHAIN_STARTED: Running '$chainTitle' ($total steps). Say ONLY one short acknowledgment (max 6 words). Do NOT call set_torch again or repeat completion — the runner handles timing and announces completion once.",
            chatNotice = "Running $total steps..."
        )
    }

    internal suspend fun executeChainSteps(
        steps: List<TimedChainStep>,
        executor: suspend (String, JsonObject) -> ToolExecutionResult,
        delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
        monotonicClockMs: () -> Long = { System.nanoTime() / 1_000_000L },
        onProgress: (stepNum: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        onVoiceAlert: (String) -> Unit = {}
    ): Pair<List<String>, List<String>> {
        val total = steps.size
        val succeeded = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for ((idx, step) in steps.withIndex()) {
            val stepNum = idx + 1
            val waitMs = step.delayBeforeMs.coerceAtLeast(0L)
            val toolLower = step.toolName.trim().lowercase()
            val isPureDelayStep = toolLower == "wait" || toolLower == "delay" || toolLower == "sleep"
            if (waitMs > 0L && !isPureDelayStep) {
                val waitStartMs = monotonicClockMs()
                logInfo("CHAIN_WAIT_START step=$stepNum/$total tool='${step.toolName}' parsedDelayMs=$waitMs startMonotonicMs=$waitStartMs")
                onProgress(stepNum, total, "Waiting ${formatDuration(((waitMs + 999L) / 1000L).toInt())} -> ${step.label}")
                delayFn(waitMs)
                val waitEndMs = monotonicClockMs()
                logInfo("CHAIN_WAIT_END step=$stepNum/$total tool='${step.toolName}' endMonotonicMs=$waitEndMs elapsedMs=${waitEndMs - waitStartMs}")
            }

            onProgress(stepNum, total, step.label)

            val outcome: ToolExecutionResult = when {
                isPureDelayStep -> {
                    val argMs = readLongFlex(step.args, "delay_ms", "delayMs")
                    val argSec = readIntFlex(step.args, "seconds", "delay_seconds", "wait_seconds", "duration", "delay")
                    val totalWaitMs = (argMs ?: argSec?.let { it * 1000L } ?: waitMs).coerceIn(1_000L, 3_600_000L)
                    val waitStartMs = monotonicClockMs()
                    logInfo("CHAIN_DELAY_STEP_START step=$stepNum/$total parsedDelayMs=$totalWaitMs startMonotonicMs=$waitStartMs")
                    delayFn(totalWaitMs)
                    val waitEndMs = monotonicClockMs()
                    logInfo("CHAIN_DELAY_STEP_END step=$stepNum/$total endMonotonicMs=$waitEndMs elapsedMs=${waitEndMs - waitStartMs}")
                    val secDisplay = ((totalWaitMs + 500L) / 1000L).toInt()
                    ToolExecutionResult("Waited ${formatDuration(secDisplay)}", "Waited ${secDisplay}s")
                }
                toolLower == "voice_wakeup" || toolLower == "notify_voice" || toolLower == "speak_alert" -> {
                    val msg = step.args["message"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?: step.args["text"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?: step.label
                    onVoiceAlert(msg)
                    ToolExecutionResult("Spoke alert: $msg", "Voice alert sent")
                }
                else -> {
                    var res = runCatching { executor(step.toolName, step.args) }.getOrElse { err ->
                        ToolExecutionResult("Error: ${err.message}", "Step error", isError = true)
                    }
                    if (res.isError) {
                        delayFn(450L)
                        res = runCatching { executor(step.toolName, step.args) }.getOrElse { err ->
                            ToolExecutionResult("Error: ${err.message}", "Step error", isError = true)
                        }
                    }
                    res
                }
            }

            if (outcome.isError) {
                failed.add("${step.label} (${outcome.chatNotice})")
            } else {
                succeeded.add(step.label)
            }

            // Short UI settle pause between consecutive app/UI steps (skip right after pure delay steps)
            if (!isPureDelayStep && stepNum < total && steps[stepNum].delayBeforeMs <= 0L) {
                delayFn(800L)
            }
        }
        return succeeded to failed
    }

    private fun readIntFlex(obj: JsonObject, vararg keys: String): Int? {
        for (key in keys) {
            val prim = obj[key]?.jsonPrimitive ?: continue
            prim.intOrNull?.let { return it }
            prim.contentOrNull?.trim()?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun readLongFlex(obj: JsonObject, vararg keys: String): Long? {
        for (key in keys) {
            val prim = obj[key]?.jsonPrimitive ?: continue
            prim.contentOrNull?.trim()?.toLongOrNull()?.let { return it }
        }
        return null
    }

    internal fun parseStepsJson(raw: String): List<TimedChainStep> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(raw).jsonArray
            arr.mapNotNull { el ->
                val obj = el.jsonObject
                val tool = obj["tool"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: obj["tool_name"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val stepArgs = runCatching { obj["args"]?.jsonObject }.getOrNull() ?: buildJsonObject {}
                val explicitMs = readLongFlex(obj, "delay_ms", "delayMs")
                val delaySec = readIntFlex(obj, "delay_seconds", "delaySeconds", "delay", "wait_seconds", "seconds")
                val resolvedMs = when {
                    explicitMs != null -> explicitMs.coerceIn(0L, 86_400_000L)
                    delaySec != null -> (delaySec.coerceIn(0, 86_400)) * 1000L
                    else -> 0L
                }
                val resolvedSec = ((resolvedMs + 999L) / 1000L).toInt()
                val label = obj["label"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { tool }
                logInfo("PARSED_STEP tool='$tool' delayMs=$resolvedMs label='$label'")
                TimedChainStep(
                    toolName = tool,
                    args = stepArgs,
                    delayBeforeSeconds = resolvedSec,
                    label = label,
                    delayBeforeMs = resolvedMs
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun deliverWakeupVoiceAndAlert(
        context: Context,
        text: String,
        liveDirectiveOverride: String? = null,
        isWakeupAlert: Boolean
    ) {
        val directive = liveDirectiveOverride
            ?: "[TIMED VOICE WAKE-UP ALERT RIGHT NOW]: Immediately speak aloud to wake/notify the user in a clear, friendly voice: '$text'"
        val spokenByLive = runCatching { liveAnnouncer?.invoke(directive) == true }.getOrDefault(false)
        if (!spokenByLive) {
            if (isWakeupAlert) {
                playWakeupChime(context)
            }
            postWakeupNotification(context, if (isWakeupAlert) "Venom AI Voice Alert" else "Venom Multi-Action Done", text)
        }
    }

    private fun playWakeupChime(context: Context) {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri)
            ringtone?.play()
        }
    }

    private fun postWakeupNotification(context: Context, title: String, body: String) {
        runCatching {
            val mgr = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    WAKEUP_CHANNEL_ID,
                    "Venom Timed Voice Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Voice wake-up alerts & completed multi-step command reports"
                }
                mgr.createNotificationChannel(ch)
            }
            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, WAKEUP_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()
            mgr.notify(notifSeq.incrementAndGet(), notif)
        }
    }

    private fun acquireBoundedWakeLock(context: Context, timeoutMs: Long): PowerManager.WakeLock? {
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "venom:timed_action_chain").apply {
                acquire(timeoutMs)
            }
        }.getOrNull()
    }

    private fun cleanupCompletedJobs(context: Context) {
        val anyRunning = activeJobs.any { it.isActive }
        if (!anyRunning) {
            MultiActionForegroundService.stop(context.applicationContext)
        }
    }

    private fun formatDuration(sec: Int): String {
        return when {
            sec < 60 -> "${sec}s"
            sec % 60 == 0 -> "${sec / 60}m"
            else -> "${sec / 60}m ${sec % 60}s"
        }
    }
}
