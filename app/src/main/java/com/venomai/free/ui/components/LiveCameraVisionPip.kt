package com.venomai.free.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Full-Screen Real Camera UI for Live AI Vision (v1.0.117).
 * Powered by CameraX (Preview FILL_CENTER + real-time ImageAnalysis JPEG streaming).
 * Features authentic real-camera controls: Flash/Torch, 1x/2x Zoom, Front/Back Lens Flip,
 * Capture & Ask Shutter button, Live Mic Voice toggle, AI Vision caption bar, and Close.
 * STRICT PRIVACY GUARANTEE:
 * - Streams compressed JPEG frames ONLY while this composable is active (Camera ON).
 * - On Close or disposal, immediately calls cameraProvider.unbindAll() and shuts down executor.
 */
@Composable
fun FullScreenLiveCameraOverlay(
    useFrontCamera: Boolean,
    connectionState: LiveConnectionState,
    isMuted: Boolean,
    liveCaption: String,
    onToggleLens: () -> Unit,
    onClose: () -> Unit,
    onMicToggle: () -> Unit,
    onCaptureAndAsk: () -> Unit,
    onFrameCaptured: (ByteArray) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastSentAtMs = remember { AtomicLong(0L) }
    val forceNextFrame = remember { AtomicBoolean(false) }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var flashEnabled by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var shutterFlash by remember { mutableStateOf(false) }

    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(160L)
            shutterFlash = false
        }
    }

    LaunchedEffect(flashEnabled, boundCamera, useFrontCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        runCatching {
            if (!useFrontCamera && cam.cameraInfo.hasFlashUnit()) {
                cam.cameraControl.enableTorch(flashEnabled)
            } else {
                cam.cameraControl.enableTorch(false)
            }
        }
    }

    LaunchedEffect(zoomRatio, boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        runCatching {
            val state = cam.cameraInfo.zoomState.value
            val maxZ = state?.maxZoomRatio ?: 4f
            cam.cameraControl.setZoomRatio(zoomRatio.coerceIn(1f, maxZ))
        }
    }

    DisposableEffect(useFrontCamera, lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null
        var boundAnalysis: ImageAnalysis? = null
        val activeGuard = AtomicBoolean(true)
        val listener = Runnable {
            runCatching {
                val provider = providerFuture.get()
                if (!activeGuard.get()) {
                    runCatching { provider.unbindAll() }
                    return@Runnable
                }
                boundProvider = provider
                provider.unbindAll()

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(android.util.Size(768, 768))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                boundAnalysis = analysis
                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        if (!activeGuard.get()) return@setAnalyzer
                        val now = System.currentTimeMillis()
                        val forced = forceNextFrame.getAndSet(false)
                        val tempC = com.venomai.free.automation.ThermalCoolingEngine.snapshot.value.tempCelsius
                        val thermalPaused = com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused
                        val camCfg = com.venomai.free.automation.ThermalVisionCadencePolicy.cameraConfig(
                            tempCelsius = tempC,
                            thermalPausedFlag = thermalPaused,
                            forcedCapture = forced
                        )
                        if (camCfg.shouldPause) return@setAnalyzer
                        if (forced || now - lastSentAtMs.get() >= camCfg.minIntervalMs) {
                            lastSentAtMs.set(now)
                            val jpeg = imageProxyToCompressedJpeg(
                                image = imageProxy,
                                quality = camCfg.jpegQuality,
                                maxDim = camCfg.maxDim,
                                mirrorHorizontally = useFrontCamera
                            )
                            if (jpeg != null && activeGuard.get()) {
                                onFrameCaptured(jpeg)
                            }
                        }
                    } finally {
                        imageProxy.close()
                    }
                }
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                if (!activeGuard.get()) {
                    runCatching { analysis.clearAnalyzer() }
                    runCatching { provider.unbindAll() }
                    return@Runnable
                }
                val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                boundCamera = cam
                if (useFrontCamera) {
                    flashEnabled = false
                }
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            activeGuard.set(false)
            runCatching { boundAnalysis?.clearAnalyzer() }
            boundAnalysis = null
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            boundCamera = null
            runCatching { boundProvider?.unbindAll() }
            boundProvider = null
            runCatching {
                if (providerFuture.isDone) providerFuture.get().unbindAll()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { analysisExecutor.shutdownNow() }
        }
    }

    val isLiveVoiceActive = connectionState != LiveConnectionState.IDLE &&
        connectionState != LiveConnectionState.ERROR
    val stateLabel = when (connectionState) {
        LiveConnectionState.SPEAKING -> "AI SPEAKING"
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> "ANALYZING"
        LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> if (isMuted) "MUTED • SEEING" else "LISTENING • SEEING"
        else -> "LIVE AI VISION"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Full-Screen Real Camera Viewfinder
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Subtle shutter flash visual when Capture & Ask is tapped
        AnimatedVisibility(
            visible = shutterFlash,
            enter = fadeIn(tween(40)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
        }

        // Top & bottom cinematic vignette gradients for crisp camera UI legibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                    )
                )
        )

        // 2. Center subtle flagship camera viewfinder framing corners
        Canvas(
            modifier = Modifier
                .size(220.dp)
                .align(Alignment.Center)
        ) {
            val corner = 24.dp.toPx()
            val stroke = 2.2.dp.toPx()
            val c = Color.White.copy(alpha = 0.55f)
            // Top-Left
            drawLine(c, Offset(0f, 0f), Offset(corner, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(0f, 0f), Offset(0f, corner), strokeWidth = stroke, cap = StrokeCap.Round)
            // Top-Right
            drawLine(c, Offset(size.width, 0f), Offset(size.width - corner, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(size.width, 0f), Offset(size.width, corner), strokeWidth = stroke, cap = StrokeCap.Round)
            // Bottom-Left
            drawLine(c, Offset(0f, size.height), Offset(corner, size.height), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(0f, size.height), Offset(0f, size.height - corner), strokeWidth = stroke, cap = StrokeCap.Round)
            // Bottom-Right
            drawLine(c, Offset(size.width, size.height), Offset(size.width - corner, size.height), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - corner), strokeWidth = stroke, cap = StrokeCap.Round)
        }

        // 3. Top Real Camera Control Bar (Live AI badge, Flash, Zoom, Close)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Live AI Vision Status Pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, Color(0xFF10B981).copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF10B981))
                )
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!useFrontCamera) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (flashEnabled) Color(0xFFF59E0B).copy(alpha = 0.9f)
                                else Color.Black.copy(alpha = 0.55f)
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
                            .clickable { flashEnabled = !flashEnabled }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (flashEnabled) "⚡ ON" else "⚡ OFF",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (flashEnabled) Color.Black else Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xCCEF4444))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close Camera",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 4. Bottom Real Camera Control Dock (Zoom pills + Live Caption + Mic / Shutter / Flip)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Zoom Selector Pills (1x / 2x)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.52f))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(1f to "1x", 2f to "2x").forEach { (z, label) ->
                    val selected = zoomRatio == z
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable { zoomRatio = z }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) Color.Black else Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Live AI Vision Caption Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = liveCaption.ifBlank {
                        if (isLiveVoiceActive) "Venom AI is seeing live — ask anything or tap shutter"
                        else "Tap Mic to talk live or tap Shutter to capture & ask AI"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Main Real Camera Action Row: [Mic Toggle] — [Shutter Capture & Ask] — [Flip Lens]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Live Mic Toggle
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isLiveVoiceActive && !isMuted -> Color(0xFF10B981)
                                    isLiveVoiceActive && isMuted -> Color(0xFFEF4444)
                                    else -> Color.White.copy(alpha = 0.20f)
                                }
                            )
                            .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            .clickable { onMicToggle() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(
                                id = if (isLiveVoiceActive && isMuted) R.drawable.ic_mic_off else R.drawable.ic_mic
                            ),
                            contentDescription = "Toggle Live Voice Mic",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = if (isLiveVoiceActive) (if (isMuted) "Muted" else "Mic Live") else "Start Voice",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Center: Authentic Real Camera Shutter Ring Button (Capture & Ask AI)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable {
                                shutterFlash = true
                                forceNextFrame.set(true)
                                onCaptureAndAsk()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_spark),
                            contentDescription = "Capture and Ask Venom AI",
                            tint = Color(0xFF0F172A),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "Ask AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Right: Flip Camera (Front / Back)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.20f))
                            .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            .clickable { onToggleLens() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "⇄",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = if (useFrontCamera) "Front" else "Back",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Legacy compact PiP retained for backward compatibility.
 */
@Composable
fun LiveCameraVisionPip(
    useFrontCamera: Boolean,
    onToggleLens: () -> Unit,
    onClose: () -> Unit,
    onFrameCaptured: (ByteArray) -> Unit,
    modifier: Modifier = Modifier
) {
    FullScreenLiveCameraOverlay(
        useFrontCamera = useFrontCamera,
        connectionState = LiveConnectionState.LISTENING,
        isMuted = false,
        liveCaption = "",
        onToggleLens = onToggleLens,
        onClose = onClose,
        onMicToggle = {},
        onCaptureAndAsk = {},
        onFrameCaptured = onFrameCaptured,
        modifier = modifier
    )
}

private fun imageProxyToCompressedJpeg(
    image: ImageProxy,
    quality: Int = 74,
    maxDim: Int = 768,
    mirrorHorizontally: Boolean = false
): ByteArray? = runCatching {
    // 1. Native CameraX toBitmap() handles YUV_420_888 rowStride/pixelStride accurately with zero color corruption
    val srcBmp: Bitmap = runCatching { image.toBitmap() }.getOrNull()
        ?: fallbackDecodeImageProxy(image)
        ?: return null

    // 2. Single-pass rotate + scale (+ optional front-camera un-mirror) to avoid double-bitmap CPU heat
    val rotation = image.imageInfo.rotationDegrees
    val srcW = srcBmp.width
    val srcH = srcBmp.height
    val longest = maxOf(srcW, srcH).coerceAtLeast(1)
    val scale = minOf(1f, maxDim.toFloat() / longest.toFloat())
    val matrix = Matrix().apply {
        if (scale < 1f) postScale(scale, scale)
        if (rotation != 0) postRotate(rotation.toFloat())
        if (mirrorHorizontally) postScale(-1f, 1f)
    }
    val finalBmp = if (!matrix.isIdentity) {
        Bitmap.createBitmap(srcBmp, 0, 0, srcW, srcH, matrix, true)
    } else {
        srcBmp
    }
    val out = ByteArrayOutputStream()
    finalBmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
    if (finalBmp !== srcBmp) finalBmp.recycle()
    srcBmp.recycle()
    out.toByteArray()
}.getOrNull()

private fun fallbackDecodeImageProxy(image: ImageProxy): Bitmap? = runCatching {
    if (image.format == ImageFormat.JPEG) {
        val buf = image.planes[0].buffer
        val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
    // Stride-aware YUV_420_888 -> NV21 conversion (never corrupts padded rows or semi-planar UV)
    val width = image.width
    val height = image.height
    val nv21 = ByteArray(width * height * 3 / 2)
    val yPlane = image.planes[0]
    val uPlane = image.planes[1]
    val vPlane = image.planes[2]
    val yBuf = yPlane.buffer
    val uBuf = uPlane.buffer
    val vBuf = vPlane.buffer
    val yRowStride = yPlane.rowStride
    val yPixelStride = yPlane.pixelStride
    var pos = 0
    for (row in 0 until height) {
        val rowStart = row * yRowStride
        if (yPixelStride == 1) {
            yBuf.position(rowStart)
            yBuf.get(nv21, pos, width)
            pos += width
        } else {
            for (col in 0 until width) {
                nv21[pos++] = yBuf.get(rowStart + col * yPixelStride)
            }
        }
    }
    val uvHeight = height / 2
    val uvWidth = width / 2
    val vRowStride = vPlane.rowStride
    val vPixelStride = vPlane.pixelStride
    val uRowStride = uPlane.rowStride
    val uPixelStride = uPlane.pixelStride
    for (row in 0 until uvHeight) {
        val vRowStart = row * vRowStride
        val uRowStart = row * uRowStride
        for (col in 0 until uvWidth) {
            nv21[pos++] = vBuf.get(vRowStart + col * vPixelStride)
            nv21[pos++] = uBuf.get(uRowStart + col * uPixelStride)
        }
    }
    val yuv = YuvImage(nv21, ImageFormat.NV21, width, height, null)
    val out = ByteArrayOutputStream()
    yuv.compressToJpeg(Rect(0, 0, width, height), 80, out)
    val bytes = out.toByteArray()
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()
