package com.venomai.free.automation

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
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
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

data class TimedChainStep(
    val toolName: String,
    val args: JsonObject = buildJsonObject {},
    val delayBeforeSeconds: Int = 0,
    val label: String = toolName
)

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
 *     notification + offline Hindi/Hinglish TTS speech while holding a bounded partial WakeLock.
 */
object TimedActionSchedulerEngine {

    private const val WAKEUP_CHANNEL_ID = "venom_timed_wakeup_channel"
    private val notifSeq = AtomicInteger(5200)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeJobs = CopyOnWriteArrayList<Job>()

    @Volatile
    private var liveAnnouncer: ((String) -> Boolean)? = null

    @Volatile
    private var stepToolExecutor: (suspend (String, JsonObject) -> ToolExecutionResult)? = null

    @Volatile
    private var fallbackTts: TextToSpeech? = null

    @Volatile
    private var fallbackTtsReady: Boolean = false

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
            val succeeded = mutableListOf<String>()
            val failed = mutableListOf<String>()

            try {
                for ((idx, step) in steps.withIndex()) {
                    val stepNum = idx + 1
                    val waitSec = step.delayBeforeSeconds.coerceAtLeast(0)
                    if (waitSec > 0) {
                        MultiActionForegroundService.updateProgress(
                            appCtx,
                            stepNum,
                            total,
                            "Waiting ${formatDuration(waitSec)} -> ${step.label}"
                        )
                        delay(waitSec * 1000L)
                    }

                    MultiActionForegroundService.updateProgress(
                        appCtx,
                        stepNum,
                        total,
                        step.label
                    )

                    val toolLower = step.toolName.trim().lowercase()
                    val outcome: ToolExecutionResult = when (toolLower) {
                        "wait", "delay", "sleep" -> {
                            val sec = (step.args["seconds"]?.jsonPrimitive?.intOrNull
                                ?: step.args["delay_seconds"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(1, 3600)
                            delay(sec * 1000L)
                            ToolExecutionResult("Waited ${formatDuration(sec)}", "Waited ${sec}s")
                        }
                        "voice_wakeup", "notify_voice", "speak_alert" -> {
                            val msg = step.args["message"]?.jsonPrimitive?.contentOrNull?.trim()
                                ?: step.args["text"]?.jsonPrimitive?.contentOrNull?.trim()
                                ?: step.label
                            deliverWakeupVoiceAndAlert(appCtx, msg, isWakeupAlert = true)
                            ToolExecutionResult("Spoke alert: $msg", "Voice alert sent")
                        }
                        else -> {
                            var res = runCatching { executor(step.toolName, step.args) }.getOrElse { err ->
                                ToolExecutionResult("Error: ${err.message}", "Step error", isError = true)
                            }
                            if (res.isError) {
                                delay(450L)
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

                    // Short UI settle pause between consecutive app/UI steps
                    if (stepNum < total && steps[stepNum].delayBeforeSeconds <= 0) {
                        delay(800L)
                    }
                }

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
            responseText = "CHAIN_STARTED: Running '$chainTitle' ($total steps silently in background with live progress notification). I will announce a crisp honest summary once all steps finish.",
            chatNotice = "Running $total steps..."
        )
    }

    private fun parseStepsJson(raw: String): List<TimedChainStep> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(raw).jsonArray
            arr.mapNotNull { el ->
                val obj = el.jsonObject
                val tool = obj["tool"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: obj["tool_name"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val stepArgs = runCatching { obj["args"]?.jsonObject }.getOrNull() ?: buildJsonObject {}
                val delaySec = obj["delay_seconds"]?.jsonPrimitive?.intOrNull
                    ?: obj["delay"]?.jsonPrimitive?.intOrNull
                    ?: 0
                val label = obj["label"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { tool }
                TimedChainStep(
                    toolName = tool,
                    args = stepArgs,
                    delayBeforeSeconds = delaySec.coerceIn(0, 86_400),
                    label = label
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
            speakFallbackTts(context, text)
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

    private fun speakFallbackTts(context: Context, text: String) {
        val appCtx = context.applicationContext
        mainHandler.post {
            val engine = fallbackTts
            if (engine != null && fallbackTtsReady) {
                runCatching {
                    engine.language = Locale("hi", "IN")
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "venom_timed_wakeup")
                }
            } else if (engine == null) {
                fallbackTts = TextToSpeech(appCtx) { status ->
                    fallbackTtsReady = status == TextToSpeech.SUCCESS
                    if (fallbackTtsReady) {
                        speakFallbackTts(appCtx, text)
                    }
                }
            }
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
