package com.venomai.free.buildstudio.web

import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.FallbackExecutionOutcome
import com.venomai.free.buildstudio.providers.PendingFallbackSwitchPrompt

enum class WebsiteBuildStage(val label: String) {
    IDLE("Idle"),
    PREPARING("Preparing Master Prompt"),
    CALLING_AI("Generating Website via AI Pipeline"),
    VALIDATING("Validating Single-File index.html"),
    SAVING("Saving Project to My Projects"),
    COMPLETED("Website Ready"),
    FAILED("Generation Failed"),
    CANCELLED("Cancelled")
}

data class WebsiteValidationResult(
    val isValid: Boolean,
    val html: String,
    val detectedSections: List<String>,
    val backendNotice: String? = null,
    val errorMessage: String? = null
)

data class WebsiteGenerationOutcome(
    val success: Boolean,
    val html: String = "",
    val detectedSections: List<String> = emptyList(),
    val backendNotice: String? = null,
    val providerUsed: BuildProviderType? = null,
    val modelUsed: String? = null,
    val fallbackOutcome: FallbackExecutionOutcome? = null,
    val errorMessage: String? = null
)

class WebsiteGeneratorEngine(
    private val fallbackExecutor: BuildStudioFallbackExecutor
) {

    fun buildSystemPrompt(): String {
        return """
            You are an expert front-end web architect building a production-ready SINGLE-FILE website.
            STRICT OUTPUT RULES:
            1. Output ONE complete self-contained `index.html` file ONLY (`<!DOCTYPE html>` through `</html>`).
            2. Embed ALL CSS inside `<style>` and ALL JavaScript inside `<script>`.
            3. NEVER build fake/dummy/placeholder demos, Lorem Ipsum, or dead buttons — fulfill EVERY detail of the user's Master Plan, brand, sections, and interactive features faithfully. If the user asks for React 18, embed React 18 + ReactDOM 18 + Babel Standalone CDN inside index.html so it runs directly in Android WebView and Chrome without npm/build tools; otherwise use clean vanilla HTML/CSS/JS.
            4. Design must be modern, responsive (mobile, tablet, desktop), accessible (`aria-label`, semantic landmarks, strong contrast), SEO-ready (`<title>`, `<meta name="description">`, `<meta name="viewport">`), and fast.
            5. Include real working navigation, interactive buttons, forms (client-side validation + honest confirmation), and smooth CSS animations.
            6. If the user requests server-side persistence, user accounts, database storage, or real payment processing, implement clean client-side UI + explain honestly inside a short `<!-- BACKEND_NOTICE: ... -->` HTML comment why a real backend/API is required (never fake real server/payment success).
        """.trimIndent()
    }

    fun buildUserPrompt(masterPrompt: String): String {
        return """
            Build a complete, polished, responsive single-file `index.html` website for this Master Prompt:
            
            ${masterPrompt.trim()}
            
            Return the full `<!DOCTYPE html>...</html>` document cleanly.
        """.trimIndent()
    }

    fun validateAndExtractSingleFileHtml(rawResponse: String): WebsiteValidationResult {
        var cleaned = rawResponse.trim()
        // Strip markdown code fence if wrapped
        val fenceRegex = Regex("^```(?:html)?\\s*([\\s\\S]*?)\\s*```$", RegexOption.IGNORE_CASE)
        fenceRegex.find(cleaned)?.let { m ->
            cleaned = m.groupValues[1].trim()
        } ?: run {
            val docIdx = cleaned.indexOf("<!DOCTYPE", ignoreCase = true)
            val htmlIdx = cleaned.indexOf("<html", ignoreCase = true)
            val startIdx = when {
                docIdx >= 0 -> docIdx
                htmlIdx >= 0 -> htmlIdx
                else -> -1
            }
            val endIdx = cleaned.lastIndexOf("</html>", ignoreCase = true)
            if (startIdx >= 0 && endIdx > startIdx) {
                cleaned = cleaned.substring(startIdx, endIdx + "</html>".length).trim()
            }
        }

        if (cleaned.isEmpty() || !cleaned.contains("<html", ignoreCase = true) || !cleaned.contains("</html>", ignoreCase = true)) {
            return WebsiteValidationResult(
                isValid = false,
                html = "",
                detectedSections = emptyList(),
                errorMessage = "Generated output did not contain a valid complete <html>...</html> document."
            )
        }

        val lower = cleaned.lowercase()
        val forbiddenTooling = listOf("next/head", "import react", "package.json", "vite/client")
        if (forbiddenTooling.any { lower.contains(it) }) {
            return WebsiteValidationResult(
                isValid = false,
                html = "",
                detectedSections = emptyList(),
                errorMessage = "Rejected output: single-file HTML must not depend on React/Next.js/npm build tools."
            )
        }

        if (!lower.contains("<body") || !lower.contains("</body>")) {
            return WebsiteValidationResult(
                isValid = false,
                html = "",
                detectedSections = emptyList(),
                errorMessage = "Generated HTML is missing a valid <body>...</body> section."
            )
        }

        val sections = mutableListOf<String>()
        if (lower.contains("<style")) sections.add("Embedded CSS")
        if (lower.contains("<script")) sections.add("Embedded JavaScript")
        if (lower.contains("<nav") || lower.contains("<header")) sections.add("Header & Navigation")
        if (lower.contains("<main") || lower.contains("<section")) sections.add("Content Sections")
        if (lower.contains("<form")) sections.add("Interactive Form")
        if (lower.contains("<footer")) sections.add("Footer")
        if (lower.contains("<meta") && lower.contains("viewport")) sections.add("Responsive Meta")

        val noticeRegex = Regex("<!--\\s*BACKEND_NOTICE:\\s*(.*?)-->", RegexOption.IGNORE_CASE)
        val backendNotice = noticeRegex.find(cleaned)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

        return WebsiteValidationResult(
            isValid = true,
            html = cleaned,
            detectedSections = sections,
            backendNotice = backendNotice
        )
    }

    suspend fun generateWebsite(
        config: BuildStudioAiConfigStorage,
        masterPrompt: String,
        projectId: String? = null,
        onStageChanged: (WebsiteBuildStage, List<String>) -> Unit = { _, _ -> },
        onConfirmFallbackSwitch: (suspend (PendingFallbackSwitchPrompt) -> Boolean)? = null
    ): WebsiteGenerationOutcome {
        val cleanPrompt = masterPrompt.trim()
        if (cleanPrompt.isEmpty()) {
            return WebsiteGenerationOutcome(
                success = false,
                errorMessage = "Please enter a website Master Prompt first."
            )
        }

        onStageChanged(WebsiteBuildStage.PREPARING, emptyList())
        onStageChanged(WebsiteBuildStage.CALLING_AI, emptyList())

        val aiOutcome = fallbackExecutor.executeInference(
            config = config,
            target = BuildTargetType.WEBSITE,
            prompt = buildUserPrompt(cleanPrompt),
            systemPrompt = buildSystemPrompt(),
            projectId = projectId,
            onConfirmFallbackSwitch = onConfirmFallbackSwitch
        )

        if (!aiOutcome.success || aiOutcome.responseText.isNullOrBlank()) {
            onStageChanged(WebsiteBuildStage.FAILED, emptyList())
            return WebsiteGenerationOutcome(
                success = false,
                providerUsed = aiOutcome.finalProvider,
                modelUsed = aiOutcome.finalModelId,
                fallbackOutcome = aiOutcome,
                errorMessage = aiOutcome.errorSummary ?: "AI website generation failed."
            )
        }

        onStageChanged(WebsiteBuildStage.VALIDATING, emptyList())
        val validation = validateAndExtractSingleFileHtml(aiOutcome.responseText)
        if (!validation.isValid) {
            onStageChanged(WebsiteBuildStage.FAILED, emptyList())
            return WebsiteGenerationOutcome(
                success = false,
                providerUsed = aiOutcome.finalProvider,
                modelUsed = aiOutcome.finalModelId,
                fallbackOutcome = aiOutcome,
                errorMessage = validation.errorMessage ?: "Invalid HTML generated."
            )
        }

        onStageChanged(WebsiteBuildStage.COMPLETED, validation.detectedSections)
        return WebsiteGenerationOutcome(
            success = true,
            html = validation.html,
            detectedSections = validation.detectedSections,
            backendNotice = validation.backendNotice,
            providerUsed = aiOutcome.finalProvider,
            modelUsed = aiOutcome.finalModelId,
            fallbackOutcome = aiOutcome
        )
    }
}
