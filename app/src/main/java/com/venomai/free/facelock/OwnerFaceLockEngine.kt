package com.venomai.free.facelock

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.media.AudioAttributes
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt

@Serializable
enum class FacePoseStep(val title: String, val instruction: String) {
    CENTER("Center (Eyes Open)", "Look straight at the camera with both eyes open"),
    LEFT("Turn Left", "Slowly turn your face slightly to the LEFT"),
    RIGHT("Turn Right", "Slowly turn your face slightly to the RIGHT"),
    UP("Look Up", "Tilt your chin slightly UP while looking forward"),
    DOWN("Look Down", "Tilt your chin slightly DOWN while looking forward")
}

@Serializable
data class FacePoseTemplate(
    val pose: FacePoseStep,
    val geometryVector: List<Float>,
    val appearanceVector: List<Float>,
    val capturedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class OwnerFaceProfile(
    val ownerName: String = "Owner",
    val poses: List<FacePoseTemplate> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun isComplete(): Boolean = poses.map { it.pose }.toSet().size >= FacePoseStep.entries.size
}

@Serializable
data class OwnerFaceLockConfig(
    val enabled: Boolean = false,
    val checkOnAppOpenAndLive: Boolean = true,
    val checkOnScreenUnlock: Boolean = true,
    val silentGalleryCapture: Boolean = true,
    val spokenIntruderWarning: Boolean = true,
    val ownerReturnVoiceReport: Boolean = true,
    val language: String = "Hinglish",
    val strictThreshold: Float = 0.78f,
    val requireEyesOpenLiveness: Boolean = true
)

@Serializable
data class IntruderEventRecord(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val similarityPercent: Int,
    val triggerSource: String,
    val galleryPhotoPath: String = "",
    val reportedToOwner: Boolean = false
)

data class FaceVerificationResult(
    val isOwner: Boolean,
    val similarity: Float,
    val similarityPercent: Int,
    val eyesOpenOk: Boolean,
    val reason: String
)

object OwnerFaceDescriptorExtractor {

    /**
     * Checks whether the detected ML Kit Face satisfies the target enrollment pose.
     * Front camera yaw sign can vary slightly across OEMs; we accept symmetric magnitude for LEFT/RIGHT
     * while ensuring LEFT and RIGHT have opposite yaw directions when both are captured.
     */
    fun matchesEnrollmentPose(
        face: Face,
        step: FacePoseStep,
        capturedLeftYawSign: Int = 0
    ): Boolean {
        val yaw = face.headEulerAngleY
        val pitch = face.headEulerAngleX
        val leftEye = face.leftEyeOpenProbability ?: 0.8f
        val rightEye = face.rightEyeOpenProbability ?: 0.8f
        val eyesOpen = leftEye >= 0.55f && rightEye >= 0.55f

        return when (step) {
            FacePoseStep.CENTER -> abs(yaw) <= 12f && abs(pitch) <= 12f && eyesOpen
            FacePoseStep.LEFT -> abs(yaw) >= 15f && abs(pitch) <= 18f
            FacePoseStep.RIGHT -> {
                if (capturedLeftYawSign != 0) {
                    (yaw * -capturedLeftYawSign) >= 15f && abs(pitch) <= 18f
                } else {
                    abs(yaw) >= 15f && abs(pitch) <= 18f
                }
            }
            FacePoseStep.UP -> pitch >= 10f && abs(yaw) <= 20f
            FacePoseStep.DOWN -> pitch <= -9f && abs(yaw) <= 20f
        }
    }

    fun isEyesOpenLivenessValid(face: Face): Boolean {
        val left = face.leftEyeOpenProbability ?: return true
        val right = face.rightEyeOpenProbability ?: return true
        return left >= 0.45f && right >= 0.45f
    }

    /**
     * Extracts normalized facial geometry ratios (16 floats) + 8x8 grayscale normalized face patch (64 floats).
     */
    fun extractTemplate(bitmap: Bitmap, face: Face, pose: FacePoseStep): FacePoseTemplate {
        val geom = extractGeometryVector(face)
        val app = extractAppearanceVector(bitmap, face.boundingBox)
        return FacePoseTemplate(pose = pose, geometryVector = geom, appearanceVector = app)
    }

    fun verifyAgainstProfile(
        bitmap: Bitmap,
        face: Face,
        profile: OwnerFaceProfile,
        config: OwnerFaceLockConfig
    ): FaceVerificationResult {
        if (profile.poses.isEmpty()) {
            return FaceVerificationResult(false, 0f, 0, false, "Owner face not enrolled yet")
        }
        val eyesOk = !config.requireEyesOpenLiveness || isEyesOpenLivenessValid(face)
        val probeGeom = extractGeometryVector(face)
        val probeApp = extractAppearanceVector(bitmap, face.boundingBox)

        var bestScore = 0f
        for (tpl in profile.poses) {
            val gSim = cosineSimilarity(probeGeom, tpl.geometryVector)
            val aSim = cosineSimilarity(probeApp, tpl.appearanceVector)
            // Weighted strict fusion: 45% facial landmark geometry + 55% normalized face appearance
            val combined = (0.45f * gSim + 0.55f * aSim).coerceIn(0f, 1f)
            if (combined > bestScore) bestScore = combined
        }

        val pct = (bestScore * 100f).toInt().coerceIn(0, 100)
        val threshold = config.strictThreshold.coerceIn(0.65f, 0.92f)
        val passed = bestScore >= threshold && eyesOk
        val reason = when {
            !eyesOk -> "Liveness check failed (eyes closed / static photo)"
            passed -> "Owner verified ($pct% match)"
            else -> "Face mismatch ($pct% < ${(threshold * 100).toInt()}% strict threshold)"
        }
        return FaceVerificationResult(
            isOwner = passed,
            similarity = bestScore,
            similarityPercent = pct,
            eyesOpenOk = eyesOk,
            reason = reason
        )
    }

    private fun extractGeometryVector(face: Face): List<Float> {
        val box = face.boundingBox
        val w = box.width().toFloat().coerceAtLeast(1f)
        val h = box.height().toFloat().coerceAtLeast(1f)
        val cx = box.exactCenterX()
        val cy = box.exactCenterY()

        val lEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val mLeft = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
        val mRight = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
        val mBot = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position
        val lCheek = face.getLandmark(FaceLandmark.LEFT_CHEEK)?.position
        val rCheek = face.getLandmark(FaceLandmark.RIGHT_CHEEK)?.position

        fun dist(a: android.graphics.PointF?, b: android.graphics.PointF?): Float {
            if (a == null || b == null) return 0f
            val dx = a.x - b.x
            val dy = a.y - b.y
            return sqrt(dx * dx + dy * dy)
        }

        val interOcular = dist(lEye, rEye).coerceAtLeast(w * 0.15f)
        val raw = listOf(
            w / h,
            interOcular / w,
            dist(lEye, nose) / interOcular,
            dist(rEye, nose) / interOcular,
            dist(nose, mBot) / interOcular,
            dist(mLeft, mRight) / interOcular,
            dist(lEye, mLeft) / interOcular,
            dist(rEye, mRight) / interOcular,
            dist(lCheek, rCheek) / interOcular,
            dist(lCheek, nose) / interOcular,
            dist(rCheek, nose) / interOcular,
            if (nose != null) (nose.x - cx) / w else 0f,
            if (nose != null) (nose.y - cy) / h else 0f,
            if (lEye != null) (lEye.y - cy) / h else 0f,
            if (rEye != null) (rEye.y - cy) / h else 0f,
            if (mBot != null) (mBot.y - cy) / h else 0f
        )
        return l2Normalize(raw)
    }

    private fun extractAppearanceVector(bitmap: Bitmap, box: Rect): List<Float> {
        val left = box.left.coerceIn(0, (bitmap.width - 2).coerceAtLeast(0))
        val top = box.top.coerceIn(0, (bitmap.height - 2).coerceAtLeast(0))
        val right = box.right.coerceIn(left + 1, bitmap.width)
        val bottom = box.bottom.coerceIn(top + 1, bitmap.height)
        val cw = (right - left).coerceAtLeast(1)
        val ch = (bottom - top).coerceAtLeast(1)

        var cropped: Bitmap? = null
        var tiny: Bitmap? = null
        return try {
            cropped = Bitmap.createBitmap(bitmap, left, top, cw, ch)
            tiny = Bitmap.createScaledBitmap(cropped, 8, 8, true)
            val lum = FloatArray(64)
            var sum = 0f
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val px = tiny.getPixel(x, y)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val v = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    lum[y * 8 + x] = v
                    sum += v
                }
            }
            val mean = sum / 64f
            // Zero-mean illumination normalization
            val centered = lum.map { it - mean }
            l2Normalize(centered)
        } catch (_: Throwable) {
            List(64) { 0f }
        } finally {
            runCatching { tiny?.recycle() }
            runCatching { cropped?.recycle() }
        }
    }

    private fun l2Normalize(vec: List<Float>): List<Float> {
        var normSq = 0f
        for (v in vec) normSq += v * v
        val norm = sqrt(normSq)
        if (norm < 1e-6f) return vec
        return vec.map { it / norm }
    }

    private fun cosineSimilarity(a: List<Float>, b: List<Float>): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        // Map [-1, 1] -> [0, 1]
        return ((dot + 1f) * 0.5f).coerceIn(0f, 1f)
    }
}

object OwnerFaceLockStore {
    private const val PREFS_NAME = "venom_owner_face_lock_enc"
    private const val PREFS_FALLBACK = "venom_owner_face_lock_fallback"
    private const val KEY_PROFILE = "owner_face_profile_json"
    private const val KEY_CONFIG = "owner_face_config_json"
    private const val KEY_INTRUDERS = "owner_face_intruders_json"
    private const val MAX_INTRUDERS = 30

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences {
        cachedPrefs?.let { return it }
        val appCtx = context.applicationContext
        fun buildEnc(): SharedPreferences {
            val masterKey = MasterKey.Builder(appCtx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                appCtx,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        val resolved = try {
            buildEnc()
        } catch (_: Throwable) {
            runCatching { appCtx.deleteSharedPreferences(PREFS_NAME) }
            try {
                buildEnc()
            } catch (_: Throwable) {
                appCtx.getSharedPreferences(PREFS_FALLBACK, Context.MODE_PRIVATE)
            }
        }
        cachedPrefs = resolved
        return resolved
    }

    fun loadProfile(context: Context): OwnerFaceProfile {
        val raw = prefs(context).getString(KEY_PROFILE, null) ?: return OwnerFaceProfile()
        return runCatching { json.decodeFromString<OwnerFaceProfile>(raw) }.getOrDefault(OwnerFaceProfile())
    }

    fun saveProfile(context: Context, profile: OwnerFaceProfile) {
        runCatching {
            prefs(context).edit().putString(KEY_PROFILE, json.encodeToString(profile)).apply()
        }
    }

    fun clearProfile(context: Context) {
        runCatching {
            prefs(context).edit().remove(KEY_PROFILE).apply()
            val cfg = loadConfig(context).copy(enabled = false)
            saveConfig(context, cfg)
        }
    }

    fun loadConfig(context: Context): OwnerFaceLockConfig {
        val raw = prefs(context).getString(KEY_CONFIG, null) ?: return OwnerFaceLockConfig()
        return runCatching { json.decodeFromString<OwnerFaceLockConfig>(raw) }.getOrDefault(OwnerFaceLockConfig())
    }

    fun saveConfig(context: Context, config: OwnerFaceLockConfig) {
        runCatching {
            prefs(context).edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
        }
    }

    fun loadIntruderEvents(context: Context): List<IntruderEventRecord> {
        val raw = prefs(context).getString(KEY_INTRUDERS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<IntruderEventRecord>>(raw) }.getOrDefault(emptyList())
    }

    fun appendIntruderEvent(context: Context, event: IntruderEventRecord) {
        val updated = (listOf(event) + loadIntruderEvents(context)).take(MAX_INTRUDERS)
        runCatching {
            prefs(context).edit().putString(KEY_INTRUDERS, json.encodeToString(updated)).apply()
        }
    }

    fun getUnreportedIntruders(context: Context): List<IntruderEventRecord> =
        loadIntruderEvents(context).filter { !it.reportedToOwner }

    fun markAllIntrudersReported(context: Context) {
        val updated = loadIntruderEvents(context).map { it.copy(reportedToOwner = true) }
        runCatching {
            prefs(context).edit().putString(KEY_INTRUDERS, json.encodeToString(updated)).apply()
        }
    }

    fun clearIntruderEvents(context: Context) {
        runCatching { prefs(context).edit().remove(KEY_INTRUDERS).apply() }
    }
}

object IntruderGallerySaver {
    fun saveIntruderPhotoToGallery(context: Context, bitmap: Bitmap): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Venom_Intruder_$stamp.jpg"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/VenomFaceGuard")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return ""
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Pictures/VenomFaceGuard/$fileName"
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "VenomFaceGuard"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                file.absolutePath
            }
        }.getOrDefault("")
    }

    fun rotateBitmapIfNeeded(bitmap: Bitmap, rotationDegrees: Int, mirrorFrontCamera: Boolean = true): Bitmap {
        if (rotationDegrees == 0 && !mirrorFrontCamera) return bitmap
        val matrix = Matrix().apply {
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
            if (mirrorFrontCamera) postScale(-1f, 1f)
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}

object FaceGuardVoiceAnnouncer {
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ready: Boolean = false
    @Volatile private var pendingText: String? = null
    @Volatile private var pendingLang: String = "Hinglish"

    fun speakIntruderWarning(context: Context, language: String) {
        val msg = when (language) {
            "English" -> "Warning! You are not the authorized owner of this phone. Your face photo has been captured and saved for the owner."
            "Hindi" -> "चेतावनी! आप इस फोन के मालिक नहीं हैं। आपकी फोटो कैमरे से सेव कर ली गई है और मालिक को बता दिया जाएगा।"
            else -> "Warning! Aap is phone ke owner nahi hain. Aapki photo capture karke gallery mein save kar li gayi hai aur owner ko turant bata diya jayega."
        }
        speak(context, msg, language)
    }

    fun speakOwnerReturnReport(context: Context, unreported: List<IntruderEventRecord>, language: String) {
        if (unreported.isEmpty()) return
        val count = unreported.size
        val latestTime = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(unreported.first().timestampMs))
        val msg = when (language) {
            "English" -> "Welcome back Boss! Alert: $count unauthorized person tried to use your phone, last at $latestTime. Their photo is saved in your Gallery inside VenomFaceGuard."
            "Hindi" -> "बॉस, सावधान! आपकी गैरमौजूदगी में $count अनजान व्यक्ति ने आपका फोन पकड़ा था, आखिरी बार $latestTime बजे। उनकी फोटो गैलरी में सेव कर दी गई है।"
            else -> "Boss, alert! Aapke na hone par $count anjaan person ne aapka phone pakda tha, last time $latestTime baje. Unki photo Gallery ke VenomFaceGuard folder mein save kar di gayi hai."
        }
        speak(context, msg, language)
    }

    private fun speak(context: Context, text: String, language: String) {
        val appCtx = context.applicationContext
        mainHandler.post {
            val engine = tts
            if (engine != null && ready) {
                speakNow(engine, text, language)
            } else {
                pendingText = text
                pendingLang = language
                if (engine == null) {
                    tts = TextToSpeech(appCtx) { status ->
                        ready = status == TextToSpeech.SUCCESS
                        if (ready) {
                            val pt = pendingText
                            val pl = pendingLang
                            pendingText = null
                            if (!pt.isNullOrBlank()) tts?.let { speakNow(it, pt, pl) }
                        }
                    }
                }
            }
        }
    }

    private fun speakNow(engine: TextToSpeech, text: String, language: String) {
        runCatching {
            engine.language = if (language == "English") Locale("en", "IN") else Locale("hi", "IN")
            engine.setSpeechRate(1.0f)
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "venom_face_guard")
        }
    }
}
