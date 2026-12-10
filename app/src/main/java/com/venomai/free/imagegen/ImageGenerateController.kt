package com.venomai.free.imagegen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Base64
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.taskagent.AgentConversationTurn
import com.venomai.free.taskagent.MultimodalPart
import com.venomai.free.taskagent.TaskAgentRuntimeBridge
import com.venomai.free.taskagent.TaskInputMode
import com.venomai.free.taskagent.TaskMediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Production controller for the `image_generate` tool:
 * - Launches & automates ChatGPT, Gemini, or Custom App via Accessibility Service
 * - Smart fallback to Chat -> Tasks Tab API if Accessibility is OFF or app is missing
 * - Captures & analyzes generated images so Venom AI can describe and review them
 */
class ImageGenerateController(context: Context) {

    private val appContext = context.applicationContext
    val store = ImageGenerateConfigStore(appContext)

    private val _config = MutableStateFlow(store.load())
    val config: StateFlow<ImageGenerateConfig> = _config.asStateFlow()

    private val _status = MutableStateFlow(ImageGenerateStatus())
    val status: StateFlow<ImageGenerateStatus> = _status.asStateFlow()

    fun updateConfig(transform: (ImageGenerateConfig) -> ImageGenerateConfig) {
        val updated = transform(_config.value)
        _config.value = updated
        store.save(updated)
    }

    fun setTargetByVoice(
        targetRaw: String,
        customPackage: String? = null,
        customAppName: String? = null
    ): String {
        val target = ImageGenerateTarget.fromId(targetRaw)
            ?: return "Unsupported target '$targetRaw'. Valid options: chatgpt, gemini, custom_app, tasks_tab."
        updateConfig { cfg ->
            cfg.copy(
                activeTarget = target,
                customAppPackage = if (!customPackage.isNullOrBlank()) customPackage.trim() else cfg.customAppPackage,
                customAppName = if (!customAppName.isNullOrBlank()) customAppName.trim() else cfg.customAppName
            )
        }
        return "Image generation target updated to ${_config.value.effectiveTargetLabel()}."
    }

    fun getStatusSummary(): String {
        val cfg = _config.value
        val st = _status.value
        return buildString {
            append("Active Image Provider: ${cfg.effectiveTargetLabel()} (${cfg.activeTarget.id}). ")
            append("Status: ${st.statusText}. ")
            if (!st.lastPrompt.isNullOrBlank()) append("Last prompt: ${st.lastPrompt}. ")
            if (!st.lastAnalysis.isNullOrBlank()) append("Last analysis: ${st.lastAnalysis.take(300)}")
        }
    }

    suspend fun generateImage(
        prompt: String,
        targetOverride: String? = null,
        liveFrameSender: ((ByteArray) -> Boolean)? = null
    ): String = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) {
            return@withContext "Image prompt missing hai. User se puchho ki kaunsi image banani hai aur 2-3 creative style ideas suggest karo."
        }

        val cfg = _config.value
        val effectiveTarget = ImageGenerateTarget.fromId(targetOverride) ?: cfg.activeTarget
        val targetLabel = if (targetOverride != null) effectiveTarget.displayName else cfg.effectiveTargetLabel()

        _status.update {
            it.copy(
                isGenerating = true,
                statusText = "$targetLabel mein image generate ho rahi hai...",
                lastPrompt = cleanPrompt,
                lastTargetLabel = targetLabel
            )
        }

        if (effectiveTarget == ImageGenerateTarget.TASKS_TAB) {
            return@withContext generateViaTasksTab(cleanPrompt, cfg, liveFrameSender)
        }

        // External app automation path (ChatGPT / Gemini / Custom App)
        val pkg = resolveExternalPackage(effectiveTarget, cfg)
        val launchIntent = pkg?.let { appContext.packageManager.getLaunchIntentForPackage(it) }
        val accessibilityReady = VenomAccessibilityService.isRunning()

        if (launchIntent == null || !accessibilityReady) {
            val reason = when {
                launchIntent == null -> "$targetLabel app device par installed nahi mila."
                else -> "Venom Accessibility Service OFF hai."
            }
            if (cfg.smartFallbackToTasksTab) {
                _status.update { it.copy(statusText = "$reason Smart fallback: Tasks Tab API mein image ban rahi hai...") }
                val fallbackRes = generateViaTasksTab(cleanPrompt, cfg, liveFrameSender)
                return@withContext "$reason Smart fallback se Tasks Tab mein image generate ki gayi:\n$fallbackRes"
            }
            _status.update { it.copy(isGenerating = false, statusText = "Failed: $reason") }
            return@withContext "$reason Please app install karein ya Permission Manager mein Automation Service ON karein."
        }

        // Launch external app cleanly
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val launched = VenomAccessibilityService.launchActivityFromBackground(launchIntent)
        if (!launched) {
            runCatching { appContext.startActivity(launchIntent) }
        }

        // Copy prompt to clipboard as reliable backup
        runCatching {
            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Venom Image Prompt", "Generate an image: $cleanPrompt"))
        }

        delay(2400L)

        // Type prompt into chat input & tap Send via Accessibility
        val fullPrompt = "Generate an image of: $cleanPrompt"
        val typed = VenomAccessibilityService.performScreenAction("type", targetLabel = null, text = fullPrompt)
        delay(600L)
        val sent = listOf("Send", "Submit", "Send message", "Ask", "Arrow", "Go").any { label ->
            VenomAccessibilityService.performScreenAction("tap", targetLabel = label)
        }

        if (!typed) {
            _status.update { it.copy(isGenerating = false, statusText = "$targetLabel opened; prompt copied to clipboard.") }
            return@withContext "$targetLabel open ho gaya hai aur image prompt clipboard par copy kar diya hai. Input box auto-focus nahi hua — paste karke send karein, phir main screen analyze kar dunga."
        }

        val waitSec = cfg.externalWaitSeconds.coerceIn(12, 45)
        _status.update {
            it.copy(statusText = "$targetLabel mein image ban rahi hai (${if (sent) "sent" else "typed"}, waiting ${waitSec}s)...")
        }
        delay(waitSec * 1000L)

        // Capture generated screen JPEG for live vision + analysis
        val screenJpeg = VenomAccessibilityService.captureScreenJpegFast(maxDim = 1080, quality = 85)
        var savedPath: String? = null
        if (screenJpeg != null && screenJpeg.isNotEmpty()) {
            liveFrameSender?.invoke(screenJpeg)
            val dir = File(appContext.filesDir, "task_media/images").apply { mkdirs() }
            val out = File(dir, "venom_ext_${System.currentTimeMillis()}.jpg")
            runCatching { out.writeBytes(screenJpeg); savedPath = out.absolutePath }
        }

        val analysis = if (cfg.autoAnalyzeAfterGenerate && screenJpeg != null) {
            analyzeImageBytes(screenJpeg, "image/jpeg", cleanPrompt, targetLabel)
        } else {
            VenomAccessibilityService.captureScreenSummary(30)
        }

        _status.update {
            it.copy(
                isGenerating = false,
                statusText = "Completed in $targetLabel",
                lastImagePath = savedPath,
                lastAnalysis = analysis
            )
        }

        buildString {
            append("$targetLabel mein image generation complete ho gayi (prompt: \"$cleanPrompt\"). ")
            if (analysis.isNotBlank()) {
                append("\nImage Analysis:\n$analysis")
            }
        }
    }

    private suspend fun generateViaTasksTab(
        prompt: String,
        cfg: ImageGenerateConfig,
        liveFrameSender: ((ByteArray) -> Boolean)?
    ): String {
        val orch = TaskAgentRuntimeBridge.orchestrator
            ?: return "Tasks Tab engine abhi initialize nahi hua. Chat -> Tasks tab ek baar open karein."

        val caption = orch.executePromptSuspend(
            prompt = prompt,
            attachments = emptyList(),
            mode = TaskInputMode.GENERATE_IMAGE,
            fromGeminiLive = true
        )
        val latestArtifact = orch.uiState.value.messages
            .lastOrNull { it.artifacts.any { a -> a.mediaType == TaskMediaType.IMAGE } }
            ?.artifacts?.lastOrNull { it.mediaType == TaskMediaType.IMAGE }

        var analysis = ""
        if (latestArtifact != null) {
            val file = File(latestArtifact.localPath)
            if (file.exists()) {
                val bytes = runCatching { file.readBytes() }.getOrNull()
                if (bytes != null) {
                    liveFrameSender?.invoke(bytes)
                    if (cfg.autoAnalyzeAfterGenerate) {
                        analysis = analyzeImageBytes(bytes, latestArtifact.mimeType, prompt, "Tasks Tab")
                    }
                }
            }
        }

        _status.update {
            it.copy(
                isGenerating = false,
                statusText = if (latestArtifact != null) "Image ready in Tasks Tab" else "Tasks Tab finished",
                lastImagePath = latestArtifact?.localPath,
                lastAnalysis = analysis.ifBlank { caption }
            )
        }

        return buildString {
            append(caption)
            if (analysis.isNotBlank()) {
                append("\n\nImage Analysis:\n$analysis")
            }
        }
    }

    suspend fun analyzeLastGeneratedImage(
        liveFrameSender: ((ByteArray) -> Boolean)? = null
    ): String = withContext(Dispatchers.IO) {
        val st = _status.value
        val file = st.lastImagePath?.let { File(it) }?.takeIf { it.exists() }
        val bytes = file?.readBytes() ?: VenomAccessibilityService.captureScreenJpegFast(maxDim = 1080, quality = 85)
            ?: return@withContext "Koi generated image ya live screen capture nahi mila analyze karne ke liye."
        liveFrameSender?.invoke(bytes)
        val mime = if (file?.extension.equals("png", true)) "image/png" else "image/jpeg"
        val analysis = analyzeImageBytes(bytes, mime, st.lastPrompt ?: "Generated image", st.lastTargetLabel ?: "Screen")
        _status.update { it.copy(lastAnalysis = analysis) }
        analysis
    }

    private suspend fun analyzeImageBytes(
        bytes: ByteArray,
        mimeType: String,
        prompt: String,
        sourceLabel: String
    ): String {
        val orch = TaskAgentRuntimeBridge.orchestrator ?: return "Image captured from $sourceLabel."
        val cfg = orch.uiState.value.config
        val apiKey = orch.configStore.getPrimaryApiKey().ifBlank { "" }
        if (apiKey.isBlank()) {
            return "Image ready in $sourceLabel (prompt: \"$prompt\"). Detailed Vision analysis ke liye Task Settings mein AI API key set karein ya Gemini Live frame dekh kar describe karega."
        }
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val res = orch.providerClient.completeChat(
            provider = cfg.primaryProvider,
            apiKey = apiKey,
            modelId = cfg.primaryModel,
            baseUrl = cfg.effectiveBaseUrl(cfg.primaryProvider),
            systemPrompt = "You are Venom AI Vision Analyzer. Describe the generated image clearly in Hinglish (3-4 crisp sentences): subject, colors, lighting, quality, and 1 short suggestion to improve it if needed.",
            turns = listOf(
                AgentConversationTurn(
                    role = "user",
                    parts = listOf(
                        MultimodalPart(text = "Analyze this image generated for prompt: '$prompt'"),
                        MultimodalPart(imageBase64 = b64, mimeType = mimeType)
                    )
                )
            )
        )
        return if (res.success) res.text else "Image ready in $sourceLabel."
    }

    private fun resolveExternalPackage(target: ImageGenerateTarget, cfg: ImageGenerateConfig): String? {
        val pm = appContext.packageManager
        return when (target) {
            ImageGenerateTarget.CHATGPT -> ImageGenerateTarget.CHATGPT.defaultPackage
            ImageGenerateTarget.GEMINI -> {
                val primary = ImageGenerateTarget.GEMINI.defaultPackage
                if (pm.getLaunchIntentForPackage(primary) != null) primary
                else "com.google.android.googlequicksearchbox"
            }
            ImageGenerateTarget.CUSTOM_APP -> cfg.customAppPackage.trim().takeIf { it.isNotBlank() }
            ImageGenerateTarget.TASKS_TAB -> null
        }
    }
}

object ImageGenerateRuntimeBridge {
    @Volatile
    var controller: ImageGenerateController? = null
}
