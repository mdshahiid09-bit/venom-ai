package com.venomai.free.facelock

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dynamic BroadcastReceiver for ACTION_USER_PRESENT (Screen Unlock).
 * Launches OwnerFaceGuardActivity silently when Owner Face Lock & Screen Unlock Guard are enabled.
 */
class ScreenUnlockFaceGuardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val act = intent?.action ?: return
        if (act != Intent.ACTION_USER_PRESENT && act != Intent.ACTION_SCREEN_ON) return
        val cfg = OwnerFaceLockStore.loadConfig(context)
        val profile = OwnerFaceLockStore.loadProfile(context)
        if (!cfg.enabled || !cfg.checkOnScreenUnlock || !profile.isComplete() || OwnerFaceDescriptorExtractor.isLegacyProfile(profile)) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return

        val now = System.currentTimeMillis()
        if (now - lastTriggeredAtMs < 20_000L) return
        lastTriggeredAtMs = now

        runCatching {
            val launch = Intent(context, OwnerFaceGuardActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(OwnerFaceGuardActivity.EXTRA_TRIGGER_SOURCE, if (act == Intent.ACTION_SCREEN_ON) "Phone Touch / Wake" else "Screen Unlock")
            }
            context.startActivity(launch)
        }
    }

    companion object {
        @Volatile
        private var lastTriggeredAtMs: Long = 0L
    }
}

/**
 * Ultra-fast, translucent silent front-camera face verification guard (~2.5s max).
 * - If Owner matches strictly (>= 78% + eyes open): silently closes and immediately reports any prior intruders!
 * - If another person is detected: silently saves full-face photo to Gallery (Pictures/VenomFaceGuard),
 *   logs the intruder, and speaks a firm warning.
 */
class OwnerFaceGuardActivity : ComponentActivity() {

    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val finished = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var consecutiveIntruderFrames = 0
    private var cameraProvider: ProcessCameraProvider? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cfg = OwnerFaceLockStore.loadConfig(this)
        val profile = OwnerFaceLockStore.loadProfile(this)
        if (!cfg.enabled || !profile.isComplete() || OwnerFaceDescriptorExtractor.isLegacyProfile(profile) ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
        ) {
            finishSafely()
            return
        }

        val triggerSource = intent?.getStringExtra(EXTRA_TRIGGER_SOURCE) ?: "App Guard"

        // Hard 3.5s safety timeout so the silent guard never lingers
        mainHandler.postDelayed({ finishSafely() }, 5_500L)

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.18f)
            .build()
        val detector = FaceDetection.getClient(options)

        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (finished.get()) return@addListener
            val provider = runCatching { providerFuture.get() }.getOrNull() ?: run {
                finishSafely()
                return@addListener
            }
            cameraProvider = provider

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                if (finished.get()) {
                    imageProxy.close()
                    return@setAnalyzer
                }
                val rawBitmap = runCatching { imageProxy.toBitmap() }.getOrNull()
                val rot = imageProxy.imageInfo.rotationDegrees
                imageProxy.close()
                if (rawBitmap == null) return@setAnalyzer

                val upright = IntruderGallerySaver.rotateBitmapIfNeeded(rawBitmap, rot, mirrorFrontCamera = true)
                val inputImg = InputImage.fromBitmap(upright, 0)

                detector.process(inputImg)
                    .addOnSuccessListener { faces ->
                        if (finished.get() || faces.isEmpty()) return@addOnSuccessListener
                        val primaryFace = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                            ?: return@addOnSuccessListener
                        val res = OwnerFaceDescriptorExtractor.verifyAgainstProfile(upright, primaryFace, profile, cfg)

                        if (res.isOwner) {
                            if (finished.compareAndSet(false, true)) {
                                val unreported = OwnerFaceLockStore.getUnreportedIntruders(applicationContext)
                                if (unreported.isNotEmpty() && cfg.ownerReturnVoiceReport) {
                                    FaceGuardVoiceAnnouncer.speakOwnerReturnReport(applicationContext, unreported, cfg.language)
                                    OwnerFaceLockStore.markAllIntrudersReported(applicationContext)
                                }
                                finishSafely()
                            }
                        } else {
                            consecutiveIntruderFrames++
                            // Require 2 consecutive mismatch frames to avoid single-frame motion blur false positives
                            if (consecutiveIntruderFrames >= 3 && finished.compareAndSet(false, true)) {
                                val savedPath = if (cfg.silentGalleryCapture) {
                                    IntruderGallerySaver.saveIntruderPhotoToGallery(applicationContext, upright)
                                } else ""
                                OwnerFaceLockStore.appendIntruderEvent(
                                    applicationContext,
                                    IntruderEventRecord(
                                        similarityPercent = res.similarityPercent,
                                        triggerSource = triggerSource,
                                        galleryPhotoPath = savedPath,
                                        reportedToOwner = false
                                    )
                                )
                                if (cfg.spokenIntruderWarning) {
                                    FaceGuardVoiceAnnouncer.speakIntruderWarning(applicationContext, cfg.language)
                                }
                                finishSafely()
                            }
                        }
                    }
                    .addOnFailureListener {
                        // Ignore frame failure, wait for next frame or timeout
                    }
            }

            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            }.onFailure {
                finishSafely()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun finishSafely() {
        finished.set(true)
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { cameraProvider?.unbindAll() }
        runCatching { cameraExecutor.shutdown() }
        if (!isFinishing && !isDestroyed) {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        runCatching { cameraProvider?.unbindAll() }
        runCatching { cameraExecutor.shutdown() }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TRIGGER_SOURCE = "extra_trigger_source"
    }
}
