package com.venomai.free.comms

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class SocialPlatform(
    val id: String,
    val label: String,
    val packageName: String,
    val storyAction: String
) {
    INSTAGRAM(
        id = "instagram",
        label = "Instagram",
        packageName = "com.instagram.android",
        storyAction = "com.instagram.share.ADD_TO_STORY"
    ),
    FACEBOOK(
        id = "facebook",
        label = "Facebook",
        packageName = "com.facebook.katana",
        storyAction = "com.facebook.stories.ADD_TO_STORY"
    );

    companion object {
        fun fromId(id: String?): SocialPlatform =
            entries.firstOrNull { it.id == id } ?: INSTAGRAM
    }
}

data class SocialMediaConfig(
    val handleWatermark: String = "",
    val defaultPlatform: SocialPlatform = SocialPlatform.INSTAGRAM,
    val dailyStoryEnabled: Boolean = false,
    val dailyStoryHour: Int = 8,
    val dailyStoryMinute: Int = 0,
    val autoPostEnabled: Boolean = false
)

data class ScheduledPostItem(
    val id: String = UUID.randomUUID().toString(),
    val topicWord: String,
    val quoteLine: String,
    val platform: SocialPlatform,
    val scheduledAtMs: Long,
    val status: String = "SCHEDULED", // "SCHEDULED", "READY_NOT_POSTED", "SHARED"
    val posterPath: String? = null
)

/**
 * Strictly filters personal memories so names, family, money, health, schedules,
 * and private details NEVER reach social posters. Only a safe 1-word interest topic is extracted.
 */
object PrivacyTopicFilter {
    private val PRIVATE_BLOCKLIST = setOf(
        "family", "mom", "dad", "mother", "father", "sister", "brother", "wife", "husband", "girlfriend",
        "salary", "money", "rupee", "bank", "loan", "debt", "paisa", "upi", "pin", "password", "otp",
        "health", "doctor", "medicine", "hospital", "pain", "anxiety", "therapy",
        "meeting", "appointment", "schedule", "address", "phone", "number", "home"
    )

    private val SAFE_INTEREST_TOPICS = mapOf(
        "coding" to "Coding",
        "android" to "Coding",
        "kotlin" to "Coding",
        "programming" to "Coding",
        "gym" to "Fitness",
        "workout" to "Fitness",
        "fitness" to "Fitness",
        "music" to "Music",
        "song" to "Music",
        "guitar" to "Music",
        "gaming" to "Gaming",
        "esports" to "Gaming",
        "travel" to "Travel",
        "coffee" to "Focus",
        "books" to "Growth",
        "reading" to "Growth",
        "design" to "Design",
        "photography" to "Creativity"
    )

    private val QUOTES_BY_TOPIC = mapOf(
        "Coding" to "Small clean commits every day build extraordinary things.",
        "Fitness" to "Discipline shows up long after motivation fades.",
        "Music" to "Every good day deserves a soundtrack that moves you forward.",
        "Gaming" to "Sharp focus turns every challenge into the next level.",
        "Travel" to "New roads open new perspectives — keep exploring.",
        "Focus" to "Protect your morning focus; the rest of the day follows.",
        "Growth" to "One percent better today beats waiting for perfection.",
        "Design" to "Simplicity is the highest form of craft.",
        "Creativity" to "Create boldly, refine quietly, and share with pride."
    )

    fun pickSafeSingleWordTopic(memoryTexts: List<String>): String {
        for (raw in memoryTexts) {
            val lower = raw.lowercase()
            if (PRIVATE_BLOCKLIST.any { lower.contains(it) }) continue
            for ((keyword, topicWord) in SAFE_INTEREST_TOPICS) {
                if (lower.contains(keyword)) return topicWord
            }
        }
        return "Focus"
    }

    fun quoteForTopic(topicWord: String): String =
        QUOTES_BY_TOPIC[topicWord] ?: "Consistency quietly builds what talent alone cannot."
}

object SocialVoiceScheduleParser {
    private val SCHEDULE_STORY_REGEX = Regex(
        pattern = "(?i)(?:kal\s+(?:subah\s+)?(\d{1,2})(?::(\d{2}))?\s*baje.*story|schedule\s+(?:a\s+)?story\s+tomorrow\s+(?:at\s+)?(\d{1,2})(?::(\d{2}))?)"
    )

    /**
     * Parses commands like "kal subah 9:00 baje ek story laga dena" and returns target epoch millis.
     */
    fun parseTomorrowStoryTimeMs(transcript: String): Long? {
        val m = SCHEDULE_STORY_REGEX.find(transcript) ?: return null
        val hour = (m.groupValues[1].ifBlank { m.groupValues[3] }).toIntOrNull()?.coerceIn(0, 23) ?: 9
        val min = (m.groupValues[2].ifBlank { m.groupValues[4] }).toIntOrNull()?.coerceIn(0, 59) ?: 0
        return Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, min)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}

object StoryPosterGenerator {
    fun generate9x16Poster(
        context: Context,
        topicWord: String,
        quoteLine: String,
        handleWatermark: String
    ): File {
        val width = 1080
        val height = 1920
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Rich modern dark gradient background
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.parseColor("#0B1020"),
                    Color.parseColor("#131E3A"),
                    Color.parseColor("#0F2D3A")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle cyan accent glow circle
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(42, 56, 189, 248)
        }
        canvas.drawCircle(width * 0.82f, height * 0.22f, 320f, glowPaint)
        glowPaint.color = Color.argb(34, 16, 185, 129)
        canvas.drawCircle(width * 0.18f, height * 0.78f, 360f, glowPaint)

        // Topic pill header
        val topicPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 42f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        canvas.drawText(topicWord.uppercase(), 100f, 640f, topicPaint)

        // Accent bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#10B981")
        }
        canvas.drawRoundRect(100f, 675f, 240f, 687f, 6f, 6f, barPaint)

        // Main quote wrapped cleanly
        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 74f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val layout = StaticLayout.Builder
            .obtain(quoteLine, 0, quoteLine.length, quotePaint, width - 200)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(22f, 1.0f)
            .build()
        canvas.save()
        canvas.translate(100f, 750f)
        layout.draw(canvas)
        canvas.restore()

        // Optional user handle watermark (blank -> no watermark at all!)
        val cleanHandle = handleWatermark.trim()
        if (cleanHandle.isNotEmpty()) {
            val normalizedHandle = if (cleanHandle.startsWith("@")) cleanHandle else "@$cleanHandle"
            val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(195, 226, 232, 240)
                textSize = 38f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            canvas.drawText(normalizedHandle, 100f, height - 150f, handlePaint)
        }

        val dir = File(context.filesDir, "social_posters").apply { mkdirs() }
        val outFile = File(dir, "venom_story_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bitmap.recycle()
        return outFile
    }
}

object SocialShareLauncher {
    fun launchStoryShare(
        context: Context,
        posterFile: File,
        platform: SocialPlatform
    ): Result<String> {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguard?.isKeyguardLocked == true) {
            return Result.failure(IllegalStateException("Device locked hai — poster ready hai, lekin post nahi hua."))
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                posterFile
            )
            val storyIntent = Intent(platform.storyAction).apply {
                setDataAndType(uri, "image/png")
                setPackage(platform.packageName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (storyIntent.resolveActivity(context.packageManager) != null) {
                context.grantUriPermission(platform.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(storyIntent)
                return Result.success("Opened ${platform.label} Story composer.")
            }
            val genericShare = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(genericShare, "Post Story to ${platform.label}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success("Opened share sheet for ${platform.label}.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

class SocialMediaStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(): SocialMediaConfig = SocialMediaConfig(
        handleWatermark = prefs.getString(KEY_HANDLE, "") ?: "",
        defaultPlatform = SocialPlatform.fromId(prefs.getString(KEY_PLATFORM, null)),
        dailyStoryEnabled = prefs.getBoolean(KEY_DAILY_STORY, false),
        dailyStoryHour = prefs.getInt(KEY_HOUR, 8),
        dailyStoryMinute = prefs.getInt(KEY_MINUTE, 0),
        autoPostEnabled = prefs.getBoolean(KEY_AUTO_POST, false)
    )

    fun saveConfig(config: SocialMediaConfig) {
        prefs.edit()
            .putString(KEY_HANDLE, config.handleWatermark.trim())
            .putString(KEY_PLATFORM, config.defaultPlatform.id)
            .putBoolean(KEY_DAILY_STORY, config.dailyStoryEnabled)
            .putInt(KEY_HOUR, config.dailyStoryHour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, config.dailyStoryMinute.coerceIn(0, 59))
            .putBoolean(KEY_AUTO_POST, config.autoPostEnabled)
            .apply()
    }

    fun loadScheduledPosts(): List<ScheduledPostItem> {
        val raw = prefs.getString(KEY_SCHEDULED_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ScheduledPostItem(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            topicWord = o.optString("topicWord", "Focus"),
                            quoteLine = o.optString("quoteLine", ""),
                            platform = SocialPlatform.fromId(o.optString("platform")),
                            scheduledAtMs = o.optLong("scheduledAtMs", 0L),
                            status = o.optString("status", "SCHEDULED"),
                            posterPath = o.optString("posterPath").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveScheduledPosts(items: List<ScheduledPostItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("topicWord", item.topicWord)
                    put("quoteLine", item.quoteLine)
                    put("platform", item.platform.id)
                    put("scheduledAtMs", item.scheduledAtMs)
                    put("status", item.status)
                    put("posterPath", item.posterPath ?: "")
                }
            )
        }
        prefs.edit().putString(KEY_SCHEDULED_JSON, arr.toString()).apply()
    }

    fun syncDailyStorySchedule(context: Context, config: SocialMediaConfig) {
        val wm = WorkManager.getInstance(context)
        if (!config.dailyStoryEnabled) {
            wm.cancelUniqueWork(DAILY_WORK_NAME)
            return
        }
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, config.dailyStoryHour)
            set(Calendar.MINUTE, config.dailyStoryMinute)
            set(Calendar.SECOND, 0)
            if (before(now)) add(Calendar.DAY_OF_MONTH, 1)
        }
        val initialDelayMs = (target.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
        val req = PeriodicWorkRequestBuilder<ScheduledStoryWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniquePeriodicWork(DAILY_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun scheduleOneOffPost(context: Context, item: ScheduledPostItem) {
        val current = loadScheduledPosts().toMutableList()
        current.add(0, item)
        saveScheduledPosts(current)

        val delayMs = (item.scheduledAtMs - System.currentTimeMillis()).coerceAtLeast(5_000L)
        val data = Data.Builder().putString("post_id", item.id).build()
        val req = OneTimeWorkRequestBuilder<ScheduledStoryWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()
        WorkManager.getInstance(context).enqueue(req)
    }

    companion object {
        private const val PREFS_NAME = "venom_social_studio_prefs"
        private const val KEY_HANDLE = "handle_watermark"
        private const val KEY_PLATFORM = "default_platform"
        private const val KEY_DAILY_STORY = "daily_story_enabled"
        private const val KEY_HOUR = "daily_story_hour"
        private const val KEY_MINUTE = "daily_story_minute"
        private const val KEY_AUTO_POST = "auto_post_enabled"
        private const val KEY_SCHEDULED_JSON = "scheduled_posts_json"
        private const val DAILY_WORK_NAME = "venom_daily_story_worker"
    }
}

class ScheduledStoryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val store = SocialMediaStore(applicationContext)
        val config = store.loadConfig()
        val postId = inputData.getString("post_id")
        val posts = store.loadScheduledPosts().toMutableList()

        val targetIndex = if (postId != null) posts.indexOfFirst { it.id == postId } else -1
        val item = if (targetIndex >= 0) {
            posts[targetIndex]
        } else {
            val topic = "Focus"
            val quote = PrivacyTopicFilter.quoteForTopic(topic)
            val created = ScheduledPostItem(
                topicWord = topic,
                quoteLine = quote,
                platform = config.defaultPlatform,
                scheduledAtMs = System.currentTimeMillis(),
                status = "READY_NOT_POSTED"
            )
            posts.add(0, created)
            created
        }

        val posterFile = item.posterPath?.let { File(it) }?.takeIf { it.exists() }
            ?: StoryPosterGenerator.generate9x16Poster(
                context = applicationContext,
                topicWord = item.topicWord,
                quoteLine = item.quoteLine,
                handleWatermark = config.handleWatermark
            )

        // Honest status rule: NEVER mark unposted items as "POSTED"
        val updatedStatus = if (config.autoPostEnabled) {
            val launchRes = SocialShareLauncher.launchStoryShare(applicationContext, posterFile, item.platform)
            if (launchRes.isSuccess) "SHARED" else "READY_NOT_POSTED"
        } else {
            "READY_NOT_POSTED"
        }

        val updatedItem = item.copy(status = updatedStatus, posterPath = posterFile.absolutePath)
        val idx = posts.indexOfFirst { it.id == item.id }
        if (idx >= 0) posts[idx] = updatedItem
        store.saveScheduledPosts(posts)
        return Result.success()
    }
}
