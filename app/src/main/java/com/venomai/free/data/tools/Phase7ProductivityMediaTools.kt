package com.venomai.free.data.tools

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.venomai.free.data.storage.VenomLocalDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Phase 7: Productivity, Personal Organizers, ML Kit QR/OCR, Media Keys, Voice Recorder & Ambient Noise.
 * 100% real Android SDK + Jetpack WorkManager + SQLite + ML Kit implementations wrapped in runCatching.
 */
object Phase7ProductivityMediaTools {

    private var activeRecorder: MediaRecorder? = null
    private var activeRecordingPath: String? = null

    private val noiseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ambientNoiseJob: Job? = null
    private var activeNoiseTrack: AudioTrack? = null

    // ─── 1. ALARM / TIMER / STOPWATCH ─────────────────────────────────────────────

    fun setAlarm(
        context: Context,
        hour: Int,
        minute: Int,
        label: String = "Venom Alarm",
        repeatDays: String? = null,
        vibrate: Boolean = true,
        vibrationPattern: String? = null,
        alarmType: String? = null,
        taskNote: String = "",
        callName: String = "",
        callNumber: String = "",
        snoozeMinutes: Int = 5
    ): JSONObject {
        return com.venomai.free.alarm.VenomAlarmTools.setAlarm(
            context = context,
            hour = hour,
            minute = minute,
            label = label,
            repeatDaysRaw = repeatDays,
            vibrate = vibrate,
            vibrationPatternRaw = vibrationPattern,
            alarmTypeRaw = alarmType,
            taskNote = taskNote,
            callName = callName,
            callNumber = callNumber,
            snoozeMinutes = snoozeMinutes
        )
    }

    fun setTimer(context: Context, seconds: Int, label: String = "Venom Timer"): JSONObject {
        return com.venomai.free.alarm.VenomAlarmTools.setTimer(
            context = context,
            seconds = seconds,
            label = label
        )
    }

    // ─── 2. CALENDAR & WORKMANAGER REMINDERS ──────────────────────────────────────

    fun scheduleReminder(context: Context, title: String, message: String, delayMinutes: Long): JSONObject {
        return runCatching {
            val safeDelay = delayMinutes.coerceIn(1L, 43200L) // 1 min to 30 days
            val data = Data.Builder()
                .putString(VenomReminderWorker.KEY_TITLE, title.ifBlank { "Venom Ai Reminder" })
                .putString(VenomReminderWorker.KEY_MESSAGE, message.ifBlank { title })
                .build()
            val work = OneTimeWorkRequestBuilder<VenomReminderWorker>()
                .setInitialDelay(safeDelay, TimeUnit.MINUTES)
                .setInputData(data)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueue(work)
            JSONObject()
                .put("status", "success")
                .put("action", "schedule_reminder")
                .put("title", title)
                .put("delay_minutes", safeDelay)
                .put("message", "Reminder '$title' scheduled for $safeDelay minute(s) from now.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Reminder scheduling failed: ${e.message}")
        }
    }

    fun createCalendarEvent(
        context: Context,
        title: String,
        description: String,
        startMillis: Long,
        durationMinutes: Long = 60L
    ): JSONObject {
        return runCatching {
            val safeStart = if (startMillis > 0L) startMillis else System.currentTimeMillis() + 3600_000L
            val safeEnd = safeStart + durationMinutes.coerceIn(5L, 1440L) * 60_000L

            val hasWrite = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_CALENDAR
            ) == PackageManager.PERMISSION_GRANTED

            if (hasWrite) {
                val calId = findPrimaryCalendarId(context)
                if (calId != null) {
                    val values = ContentValues().apply {
                        put(CalendarContract.Events.DTSTART, safeStart)
                        put(CalendarContract.Events.DTEND, safeEnd)
                        put(CalendarContract.Events.TITLE, title.ifBlank { "Venom Ai Event" })
                        put(CalendarContract.Events.DESCRIPTION, description)
                        put(CalendarContract.Events.CALENDAR_ID, calId)
                        put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                    }
                    val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                    if (uri != null) {
                        return JSONObject()
                            .put("status", "success")
                            .put("action", "create_calendar_event")
                            .put("title", title)
                            .put("message", "Calendar event '$title' saved directly to your calendar.")
                    }
                }
            }

            // Fallback: open native Calendar insert screen pre-filled
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Venom Ai Event" })
                putExtra(CalendarContract.Events.DESCRIPTION, description)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, safeStart)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, safeEnd)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            when (
                BalSafeLauncher.launchActivity(
                    context = context,
                    intent = intent,
                    fallbackTitle = "Add Calendar Event",
                    fallbackBody = "Tap to save '$title' to your Calendar."
                )
            ) {
                BalLaunchResult.LAUNCHED -> JSONObject()
                    .put("status", "opened_calendar")
                    .put("title", title)
                    .put("message", "Opened Calendar with '$title' pre-filled. Tap Save to confirm.")
                BalLaunchResult.NOTIFICATION_FALLBACK -> JSONObject()
                    .put("status", "notification_sent")
                    .put("title", title)
                    .put("message", "Android blocked background launch. Tap the notification to save '$title' in Calendar.")
                else -> JSONObject()
                    .put("status", "error")
                    .put("message", "No compatible Calendar app found for '$title'.")
            }
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Calendar error: ${e.message}")
        }
    }

    private fun findPrimaryCalendarId(context: Context): Long? {
        return runCatching {
            val projection = arrayOf(CalendarContract.Calendars._ID)
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }.getOrNull()
    }

    // ─── 3. EXPENSES, VOICE NOTES & HABITS (SQLite) ───────────────────────────────

    fun addExpense(context: Context, amount: Double, currency: String, category: String, note: String): JSONObject {
        return runCatching {
            val db = VenomLocalDatabase.getInstance(context)
            val id = db.addExpense(amount, currency, category, note)
            JSONObject()
                .put("status", "success")
                .put("id", id)
                .put("amount", amount)
                .put("currency", currency.ifBlank { "INR" })
                .put("category", category.ifBlank { "General" })
                .put("message", "Logged expense of $amount ${currency.ifBlank { "INR" }} under ${category.ifBlank { "General" }}.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to save expense: ${e.message}")
        }
    }

    fun getExpenseSummary(context: Context, days: Int = 30): JSONObject {
        return runCatching {
            val since = System.currentTimeMillis() - days.coerceIn(1, 365) * 86400_000L
            val summary = VenomLocalDatabase.getInstance(context).getExpenseSummary(since)
            summary.put("status", "success").put("days", days)
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to read expenses: ${e.message}")
        }
    }

    /**
     * Pure JVM filter used by search_notes / list_notes so locked, trashed, and archived notes
     * stay private and clean while active notes match title, content, or tags.
     */
    fun filterNotesForVoiceQuery(
        notes: List<com.venomai.free.notes.VenomNoteItem>,
        query: String,
        limit: Int = 15
    ): List<com.venomai.free.notes.VenomNoteItem> {
        val active = notes.filter { !it.isInTrash && !it.archived && !it.isLocked }
        val q = query.trim().lowercase()
        val matched = if (q.isBlank()) {
            active
        } else {
            active.filter { n ->
                n.title.lowercase().contains(q) ||
                    n.content.lowercase().contains(q) ||
                    n.tags.any { it.lowercase().contains(q) } ||
                    n.folder.lowercase().contains(q)
            }
        }
        return matched.sortedByDescending { it.updatedAtMs }.take(limit.coerceIn(1, 50))
    }

    fun addVoiceNote(context: Context, title: String, content: String, tags: String = ""): JSONObject {
        return runCatching {
            val cleanContent = content.trim()
            if (cleanContent.isEmpty()) {
                return@runCatching JSONObject()
                    .put("status", "error")
                    .put("message", "Note content cannot be empty.")
            }
            val cleanTitle = title.trim()
                .takeIf { it.isNotBlank() && !it.equals("Quick Note", ignoreCase = true) }
                ?: com.venomai.free.notes.VenomNotesRuntime.autoTitleFromContent(cleanContent)
            val parsedTags = tags.split(",")
                .map { it.trim().removePrefix("#") }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
            val saved = com.venomai.free.notes.VenomNotesRuntime.store(context).upsertNote(
                id = null,
                title = cleanTitle,
                content = cleanContent,
                category = com.venomai.free.notes.VenomNoteCategory.NOTE,
                tags = parsedTags
            )
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("store", "venom_notes_studio")
                .put("id", saved.id)
                .put("title", saved.normalizedTitle())
                .put("content", saved.content)
                .put("tags", JSONArray(saved.tags))
                .put("message", "Saved note '${saved.normalizedTitle()}' in Venom Notes Studio.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to save note in Venom Notes: ${e.message}")
        }
    }

    fun searchVoiceNotes(context: Context, query: String): JSONObject {
        return runCatching {
            val store = com.venomai.free.notes.VenomNotesRuntime.store(context)
            val matched = filterNotesForVoiceQuery(store.notesFlow.value, query, limit = 15)
            val notesArr = JSONArray()
            matched.forEach { n ->
                notesArr.put(
                    JSONObject()
                        .put("id", n.id)
                        .put("title", n.normalizedTitle())
                        .put("content", n.content)
                        .put("category", n.category.label)
                        .put("tags", JSONArray(n.tags))
                        .put("pinned", n.pinned)
                        .put("updated_at_ms", n.updatedAtMs)
                )
            }
            val summaryMsg = if (matched.isEmpty()) {
                if (query.isBlank()) "No notes saved in Venom Notes Studio yet."
                else "No matching notes found in Venom Notes Studio for '$query'."
            } else {
                val preview = matched.take(5).joinToString("; ") { n ->
                    "${n.normalizedTitle()}: ${n.content.replace('\n', ' ').trim().take(70)}"
                }
                "Found ${matched.size} note(s) in Venom Notes Studio: $preview"
            }
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("store", "venom_notes_studio")
                .put("count", matched.size)
                .put("notes", notesArr)
                .put("message", summaryMsg)
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to read notes from Venom Notes: ${e.message}")
        }
    }

    fun logHabit(context: Context, habitName: String): JSONObject {
        return runCatching {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val res = VenomLocalDatabase.getInstance(context).logHabit(habitName, today)
            res.put("status", "success")
                .put("message", "Habit '${res.optString("habit")}' checked in! Current streak: ${res.optInt("streak")} day(s).")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to log habit: ${e.message}")
        }
    }

    fun listHabits(context: Context): JSONObject {
        return runCatching {
            val habits = VenomLocalDatabase.getInstance(context).listHabits()
            JSONObject().put("status", "success").put("count", habits.length()).put("habits", habits)
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to list habits: ${e.message}")
        }
    }

    // ─── 4. ML KIT QR / BARCODE & OCR SCANNER ─────────────────────────────────────

    suspend fun scanQrFromJpeg(jpegBytes: ByteArray?): JSONObject {
        if (jpegBytes == null || jpegBytes.isEmpty()) {
            return JSONObject()
                .put("status", "camera_required")
                .put("message", "Please turn on the Live Camera PiP first so I can scan the QR code or barcode.")
        }
        val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: return JSONObject().put("status", "error").put("message", "Could not decode camera frame.")
        val scanner = runCatching { BarcodeScanning.getClient() }.getOrElse { e ->
            if (!bitmap.isRecycled) bitmap.recycle()
            return JSONObject().put("status", "error").put("message", "QR scanner unavailable: ${e.message}")
        }
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val results = suspendCancellableCoroutine<JSONArray> { cont ->
                scanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        val arr = JSONArray()
                        barcodes.forEach { b ->
                            arr.put(
                                JSONObject()
                                    .put("raw_value", b.rawValue ?: "")
                                    .put("display_value", b.displayValue ?: "")
                                    .put("format", b.format)
                            )
                        }
                        if (cont.isActive) cont.resume(arr)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(JSONArray())
                    }
            }
            JSONObject()
                .put("status", if (results.length() > 0) "success" else "none_found")
                .put("count", results.length())
                .put("barcodes", results)
                .put(
                    "message",
                    if (results.length() > 0) "Detected ${results.length()} QR/barcode(s)."
                    else "No QR code or barcode detected in the current camera frame."
                )
        } catch (e: Throwable) {
            JSONObject().put("status", "error").put("message", "QR scan failed: ${e.message}")
        } finally {
            runCatching { scanner.close() }
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    suspend fun extractOcrFromJpeg(jpegBytes: ByteArray?): JSONObject {
        if (jpegBytes == null || jpegBytes.isEmpty()) {
            return JSONObject()
                .put("status", "camera_required")
                .put("message", "Please turn on the Live Camera PiP first so I can read text from the document.")
        }
        val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: return JSONObject().put("status", "error").put("message", "Could not decode camera frame.")
        val recognizer = runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }.getOrElse { e ->
            if (!bitmap.isRecycled) bitmap.recycle()
            return JSONObject().put("status", "error").put("message", "OCR recognizer unavailable: ${e.message}")
        }
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val text = suspendCancellableCoroutine<String> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        if (cont.isActive) cont.resume(visionText.text ?: "")
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume("")
                    }
            }
            JSONObject()
                .put("status", if (text.isNotBlank()) "success" else "none_found")
                .put("text", text.take(2500))
                .put(
                    "message",
                    if (text.isNotBlank()) "Extracted text from camera frame."
                    else "No readable text detected in the current camera frame."
                )
        } catch (e: Throwable) {
            JSONObject().put("status", "error").put("message", "OCR scan failed: ${e.message}")
        } finally {
            runCatching { recognizer.close() }
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    // ─── 5. MEDIA CONTROLS, VOICE RECORDER & AMBIENT NOISE ────────────────────────

    fun controlMedia(context: Context, command: String): JSONObject {
        return runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return JSONObject().put("status", "error").put("message", "AudioManager unavailable.")
            val keyCode = when (command.lowercase().trim()) {
                "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
                "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                "toggle", "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
                "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
                else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            }
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            JSONObject()
                .put("status", "success")
                .put("command", command)
                .put("message", "Sent media command: $command.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Media control failed: ${e.message}")
        }
    }

    fun controlVoiceRecorder(context: Context, action: String): JSONObject {
        return runCatching {
            val act = action.lowercase().trim()
            if (act == "stop") {
                val path = activeRecordingPath
                activeRecorder?.apply {
                    runCatching { stop() }
                    runCatching { release() }
                }
                activeRecorder = null
                activeRecordingPath = null
                return JSONObject()
                    .put("status", "success")
                    .put("action", "stop")
                    .put("file_path", path ?: "")
                    .put("message", if (path != null) "Voice recording saved to $path." else "No active voice recording.")
            }

            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return JSONObject()
                    .put("status", "permission_required")
                    .put("message", "Microphone permission is required to record voice memos.")
            }

            activeRecorder?.runCatching { stop(); release() }
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            val outFile = File(dir, "venom_memo_${System.currentTimeMillis()}.m4a")
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(128000)
            recorder.setAudioSamplingRate(44100)
            recorder.setOutputFile(outFile.absolutePath)
            recorder.prepare()
            recorder.start()

            activeRecorder = recorder
            activeRecordingPath = outFile.absolutePath

            JSONObject()
                .put("status", "success")
                .put("action", "start")
                .put("file_path", outFile.absolutePath)
                .put("message", "Voice memo recording started.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Voice recorder failed: ${e.message}")
        }
    }

    fun controlAmbientNoise(action: String, mode: String = "rain"): JSONObject {
        return runCatching {
            val act = action.lowercase().trim()
            if (act == "stop" || act == "off") {
                ambientNoiseJob?.cancel()
                ambientNoiseJob = null
                activeNoiseTrack?.runCatching { stop(); release() }
                activeNoiseTrack = null
                return JSONObject()
                    .put("status", "success")
                    .put("action", "stop")
                    .put("message", "Ambient noise stopped.")
            }

            ambientNoiseJob?.cancel()
            activeNoiseTrack?.runCatching { stop(); release() }

            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            activeNoiseTrack = track
            track.play()

            val soundMode = mode.lowercase().trim()
            ambientNoiseJob = noiseScope.launch {
                val buf = ShortArray(2048)
                var lastBrown = 0.0
                var phase = 0.0
                while (isActive) {
                    for (i in buf.indices) {
                        val sample = when {
                            soundMode.contains("brown") || soundMode.contains("rain") || soundMode.contains("ocean") -> {
                                val white = Random.nextDouble(-1.0, 1.0)
                                lastBrown = (lastBrown + 0.04 * white).coerceIn(-1.0, 1.0)
                                lastBrown * 0.45
                            }
                            soundMode.contains("focus") || soundMode.contains("drone") || soundMode.contains("hum") -> {
                                phase += 2.0 * PI * 174.0 / sampleRate
                                sin(phase) * 0.25 + Random.nextDouble(-0.04, 0.04)
                            }
                            else -> Random.nextDouble(-0.22, 0.22)
                        }
                        buf[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    runCatching { track.write(buf, 0, buf.size) }
                }
            }

            JSONObject()
                .put("status", "success")
                .put("action", "start")
                .put("mode", soundMode)
                .put("message", "Playing $soundMode ambient focus audio.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Ambient noise failed: ${e.message}")
        }
    }
}
