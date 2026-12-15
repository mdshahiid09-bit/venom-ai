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
import kotlin.math.atan2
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
    val strictThreshold: Float = 0.62f,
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

    const val V2_APPEARANCE_DIM = 128

    /**
     * Checks whether the detected ML Kit Face satisfies the target enrollment pose.
     * Front camera yaw sign can vary across OEMs; we accept symmetric magnitude for LEFT/RIGHT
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
        val eyesOpen = leftEye >= 0.40f && rightEye >= 0.40f

        return when (step) {
            FacePoseStep.CENTER -> abs(yaw) <= 14f && abs(pitch) <= 14f && eyesOpen
            FacePoseStep.LEFT -> abs(yaw) >= 13f && abs(pitch) <= 20f
            FacePoseStep.RIGHT -> {
                if (capturedLeftYawSign != 0) {
                    (yaw * -capturedLeftYawSign) >= 13f && abs(pitch) <= 20f
                } else {
                    abs(yaw) >= 13f && abs(pitch) <= 20f
                }
            }
            FacePoseStep.UP -> pitch >= 8f && abs(yaw) <= 22f
            FacePoseStep.DOWN -> pitch <= -7f && abs(yaw) <= 22f
        }
    }

    /**
     * Glasses & downward-gaze safe eye-open liveness check:
     * Prevents false rejects when owner looks slightly down at the phone screen,
     * while still blocking closed-eye / sleeping face attempts.
     */
    fun isEyesOpenLivenessValid(face: Face): Boolean {
        val left = face.leftEyeOpenProbability
        val right = face.rightEyeOpenProbability
        if (left == null && right == null) return true
        val l = left ?: right ?: 0.8f
        val r = right ?: left ?: 0.8f
        return (l >= 0.25f || r >= 0.25f) && ((l + r) * 0.5f >= 0.22f)
    }

    /**
     * Extracts V2 high-accuracy biometric template:
     * - 16-dim mean-centered discriminative facial landmark geometry ratios
     * - 128-dim eye-aligned, inner-face cropped, illumination-invariant Sobel gradient + local contrast descriptor
     */
    fun extractTemplate(bitmap: Bitmap, face: Face, pose: FacePoseStep): FacePoseTemplate {
        val geom = extractGeometryVector(face)
        val app = extractAlignedStructuralVector(bitmap, face)
        return FacePoseTemplate(pose = pose, geometryVector = geom, appearanceVector = app)
    }

    fun isLegacyProfile(profile: OwnerFaceProfile): Boolean {
        return profile.poses.isNotEmpty() && profile.poses.any { it.appearanceVector.size != V2_APPEARANCE_DIM }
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
        if (isLegacyProfile(profile)) {
            return FaceVerificationResult(
                isOwner = false,
                similarity = 0f,
                similarityPercent = 0,
                eyesOpenOk = true,
                reason = "Face Lock V2 upgraded — tap Re-Enroll once (5 sec) for accurate matching"
            )
        }
        val eyesOk = !config.requireEyesOpenLiveness || isEyesOpenLivenessValid(face)
        val probeGeom = extractGeometryVector(face)
        val probeApp = extractAlignedStructuralVector(bitmap, face)

        var bestScore = 0f
        var bestApp = 0f
        var bestGeom = 0f
        for (tpl in profile.poses) {
            val gSim = signedCosineSimilarity(probeGeom, tpl.geometryVector)
            val aSim = signedCosineSimilarity(probeApp, tpl.appearanceVector)
            // 30% centered landmark geometry + 70% illumination-invariant inner-face structural descriptor
            val combined = (0.30f * gSim + 0.70f * aSim).coerceIn(0f, 1f)
            if (combined > bestScore) {
                bestScore = combined
                bestApp = aSim
                bestGeom = gSim
            }
        }

        val pct = (bestScore * 100f).toInt().coerceIn(0, 100)
        // Map legacy saved 0.78f config cleanly into calibrated V2 signed-cosine range [0.55f..0.75f]
        val effectiveThreshold = if (config.strictThreshold >= 0.75f) 0.62f else config.strictThreshold.coerceIn(0.52f, 0.76f)
        // Both combined score AND structural appearance must pass to prevent different-person spoofs
        val passed = bestScore >= effectiveThreshold && bestApp >= (effectiveThreshold - 0.06f) && eyesOk
        val reason = when {
            !eyesOk -> "Liveness check failed (eyes closed)"
            passed -> "Owner verified ($pct% match | Struct ${(bestApp * 100).toInt()}%)"
            else -> "Face mismatch ($pct% < ${(effectiveThreshold * 100).toInt()}%)"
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

        val interOcular = dist(lEye, rEye).coerceAtLeast(w * 0.25f)
        // Subtract canonical average human ratios so different people separate cleanly in signed cosine space!
        val raw = listOf(
            (w / h) - 0.85f,
            (interOcular / w) - 0.44f,
            (dist(lEye, nose) / interOcular) - 0.72f,
            (dist(rEye, nose) / interOcular) - 0.72f,
            (dist(nose, mBot) / interOcular) - 0.56f,
            (dist(mLeft, mRight) / interOcular) - 0.76f,
            (dist(lEye, mLeft) / interOcular) - 1.05f,
            (dist(rEye, mRight) / interOcular) - 1.05f,
            (dist(lCheek, rCheek) / interOcular) - 1.38f,
            (dist(lCheek, nose) / interOcular) - 0.74f,
            (dist(rCheek, nose) / interOcular) - 0.74f,
            if (nose != null) ((nose.x - cx) / w) else 0f,
            if (nose != null) ((nose.y - cy) / h) - 0.04f else 0f,
            if (lEye != null) ((lEye.y - cy) / h) + 0.16f else 0f,
            if (rEye != null) ((rEye.y - cy) / h) + 0.16f else 0f,
            if (mBot != null) ((mBot.y - cy) / h) - 0.26f else 0f
        )
        return l2Normalize(raw)
    }

    /**
     * Eye-aligned tight inner-face crop -> 16x16 illumination-invariant Sobel gradient (Gx, Gy)
     * pooled into 4x4 spatial cells x 8 directional/contrast bins = 128-dim L2-normalized descriptor.
     * Highly robust across bright/dim room lighting while strongly discriminating different people!
     */
    private fun extractAlignedStructuralVector(bitmap: Bitmap, face: Face): List<Float> {
        val box = face.boundingBox
        val lEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position

        // Tight inner-face crop (inset 10% horizontally, 8% vertically) to exclude hair/background
        val insetX = (box.width() * 0.10f).toInt()
        val insetY = (box.height() * 0.08f).toInt()
        val left = (box.left + insetX).coerceIn(0, (bitmap.width - 2).coerceAtLeast(0))
        val top = (box.top + insetY).coerceIn(0, (bitmap.height - 2).coerceAtLeast(0))
        val right = (box.right - insetX).coerceIn(left + 1, bitmap.width)
        val bottom = (box.bottom - insetY).coerceIn(top + 1, bitmap.height)
        val cw = (right - left).coerceAtLeast(1)
        val ch = (bottom - top).coerceAtLeast(1)

        var cropped: Bitmap? = null
        var aligned: Bitmap? = null
        var grid: Bitmap? = null
        return try {
            cropped = Bitmap.createBitmap(bitmap, left, top, cw, ch)
            // Level the eye line if both eyes are detected (handles head roll up to +-35 deg)
            val rollDeg = if (lEye != null && rEye != null && abs(rEye.x - lEye.x) > 4f) {
                Math.toDegrees(atan2((rEye.y - lEye.y).toDouble(), (rEye.x - lEye.x).toDouble())).toFloat()
                    .coerceIn(-35f, 35f)
            } else 0f

            val sourceForGrid = if (abs(rollDeg) >= 2.5f) {
                val m = Matrix().apply { postRotate(-rollDeg) }
                aligned = Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height, m, true)
                aligned
            } else {
                cropped
            }

            grid = Bitmap.createScaledBitmap(sourceForGrid, 16, 16, true)
            val lum = Array(16) { FloatArray(16) }
            var sum = 0f
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val px = grid.getPixel(x, y)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val v = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    lum[y][x] = v
                    sum += v
                }
            }
            val mean = sum / 256f
            var varSum = 0f
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val d = lum[y][x] - mean
                    varSum += d * d
                }
            }
            val std = sqrt(varSum / 256f).coerceAtLeast(0.05f)
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    lum[y][x] = ((lum[y][x] - mean) / std).coerceIn(-3f, 3f)
                }
            }

            // Build 4x4 spatial cells x 8 features (mean, std, posGx, negGx, posGy, negGy, diag1, diag2) = 128 floats
            val feat = ArrayList<Float>(V2_APPEARANCE_DIM)
            for (cyCell in 0 until 4) {
                for (cxCell in 0 until 4) {
                    var cMean = 0f
                    var posGx = 0f
                    var negGx = 0f
                    var posGy = 0f
                    var negGy = 0f
                    var diag1 = 0f
                    var diag2 = 0f
                    var energy = 0f
                    val y0 = cyCell * 4
                    val x0 = cxCell * 4
                    for (dy in 0 until 4) {
                        val y = y0 + dy
                        val ym = (y - 1).coerceAtLeast(0)
                        val yp = (y + 1).coerceAtMost(15)
                        for (dx in 0 until 4) {
                            val x = x0 + dx
                            val xm = (x - 1).coerceAtLeast(0)
                            val xp = (x + 1).coerceAtMost(15)
                            val v = lum[y][x]
                            cMean += v
                            val gx = (lum[y][xp] - lum[y][xm]) * 0.5f
                            val gy = (lum[yp][x] - lum[ym][x]) * 0.5f
                            if (gx >= 0f) posGx += gx else negGx += -gx
                            if (gy >= 0f) posGy += gy else negGy += -gy
                            diag1 += (lum[yp][xp] - lum[ym][xm]) * 0.5f
                            diag2 += (lum[yp][xm] - lum[ym][xp]) * 0.5f
                            energy += sqrt(gx * gx + gy * gy)
                        }
                    }
                    feat.add(cMean / 16f)
                    feat.add(energy / 16f)
                    feat.add(posGx / 16f)
                    feat.add(negGx / 16f)
                    feat.add(posGy / 16f)
                    feat.add(negGy / 16f)
                    feat.add(diag1 / 16f)
                    feat.add(diag2 / 16f)
                }
            }
            l2Normalize(feat)
        } catch (_: Throwable) {
            List(V2_APPEARANCE_DIM) { 0f }
        } finally {
            runCatching { grid?.recycle() }
            runCatching { aligned?.recycle() }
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

    /**
     * True signed cosine similarity clamped to [0, 1] — NO artificial (dot+1)/2 inflation!
     */
    private fun signedCosineSimilarity(a: List<Float>, b: List<Float>): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return dot.coerceIn(0f, 1f)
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
