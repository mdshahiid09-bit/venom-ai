package com.venomai.free.buildstudio.intelligence

import com.venomai.free.buildstudio.storage.BuildProjectIntelligence
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProject
import com.venomai.free.buildstudio.web.WebsitePatchEngine

data class ProjectInspectionReport(
    val projectId: String,
    val projectName: String,
    val type: BuildProjectType,
    val purpose: String,
    val fileCount: Int,
    val fileReferences: List<String>,
    val implementedItems: List<String>,
    val pendingItems: List<String>,
    val detectedIssues: List<String>,
    val verificationStatusLabel: String,
    val hostingSummary: String,
    val summaryText: String
)

object BuildStudioProjectIntelligenceEngine {

    /**
     * Resolves the best matching local project from a natural-language query or voice command.
     */
    fun findMatchingProject(
        query: String,
        projects: List<BuildStudioProject>
    ): BuildStudioProject? {
        if (projects.isEmpty()) return null
        val q = query.trim().lowercase()
        // 1. Exact or substring project name match
        projects.firstOrNull { q.contains(it.name.lowercase()) }?.let { return it }
        // 2. Token overlap with name / tags / purpose
        val tokens = q.split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }
        if (tokens.isNotEmpty()) {
            val scored = projects.map { p ->
                val haystack = "${p.name} ${p.folder} ${p.tags.joinToString(" ")} ${p.intelligence.purpose}".lowercase()
                val score = tokens.count { haystack.contains(it) }
                p to score
            }.filter { it.second > 0 }.maxByOrNull { it.second }
            if (scored != null) return scored.first
        }
        // 3. Fallback by project type keywords
        return when {
            q.contains("android") || q.contains("apk") || q.contains("zip") ->
                projects.firstOrNull { it.type == BuildProjectType.ANDROID_APP } ?: projects.first()
            q.contains("website") || q.contains("site") || q.contains("web") || q.contains("html") ->
                projects.firstOrNull { it.type == BuildProjectType.WEBSITE } ?: projects.first()
            else -> projects.first()
        }
    }

    /**
     * Inspects actual local files on disk + stored Project Intelligence to report
     * completed sections, pending work, and real issues/errors.
     */
    fun inspectProject(
        project: BuildStudioProject,
        files: Map<String, String>
    ): ProjectInspectionReport {
        val fileRefs = files.keys.sorted()
        val implemented = mutableListOf<String>()
        val pending = mutableListOf<String>()
        val issues = mutableListOf<String>()

        when (project.type) {
            BuildProjectType.WEBSITE -> {
                val html = files["index.html"] ?: project.currentVersion()?.filesSnapshot?.get("index.html").orEmpty()
                if (html.isBlank()) {
                    issues.add("Missing index.html on local disk.")
                } else {
                    val lower = html.lowercase()
                    if (lower.contains("<header") || lower.contains("<nav")) implemented.add("Header & Navigation")
                    if (lower.contains("<main") || lower.contains("<section")) implemented.add("Content Sections")
                    if (lower.contains("<form")) implemented.add("Interactive Form")
                    if (lower.contains("<footer")) implemented.add("Footer")
                    if (lower.contains("<style")) implemented.add("Embedded CSS")
                    if (lower.contains("<script")) implemented.add("Embedded JavaScript")
                    if (!lower.contains("viewport")) issues.add("Missing responsive viewport <meta> tag.")
                    val elements = WebsitePatchEngine.extractEditableElements(html)
                    implemented.add("${elements.size} editable DOM blocks")
                    val backendNotice = Regex("<!--\\s*BACKEND_NOTICE:\\s*(.*?)-->", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.getOrNull(1)?.trim()
                    if (!backendNotice.isNullOrBlank()) {
                        pending.add("Backend integration: $backendNotice")
                    }
                }
                if (project.hosting.siteUrl.isBlank()) {
                    pending.add("Website deployment / live URL not configured yet.")
                } else if (!project.hosting.isVerifiedLive) {
                    pending.add("Live URL (${project.hosting.siteUrl}) saved but not verified HTTP 200 yet.")
                }
            }
            BuildProjectType.ANDROID_APP -> {
                if (fileRefs.any { it.endsWith("MainActivity.kt") }) implemented.add("MainActivity.kt entry screen")
                if (fileRefs.any { it.endsWith("build.gradle.kts") }) implemented.add("Gradle Kotlin DSL config")
                if (fileRefs.any { it.endsWith("AndroidManifest.xml") }) implemented.add("AndroidManifest.xml")
                if (fileRefs.any { it.contains("src/test/") }) implemented.add("Unit test scaffold")
                if (project.zipArtifactFileName.isBlank()) {
                    issues.add("Project ZIP archive has not been packaged yet.")
                } else {
                    implemented.add("Packaged ZIP (${project.zipArtifactFileName})")
                }
                pending.add("Gradle compile/unit test verification in JDK 17 + Android SDK environment (${project.verificationStatus.label}).")
            }
        }

        implemented.addAll(project.intelligence.implementedFeatures)
        pending.addAll(project.intelligence.pendingFeatures)

        val hostingSummary = if (project.hosting.siteUrl.isNotBlank()) {
            "${project.hosting.providerLabel}: ${project.hosting.siteUrl} (${if (project.hosting.isVerifiedLive) "Verified Live" else "Unverified"})"
        } else {
            "Not deployed yet"
        }

        val purpose = project.intelligence.purpose.ifBlank {
            project.currentVersion()?.promptSummary?.take(120).orEmpty().ifBlank { "${project.type.label} workspace" }
        }

        val summary = buildString {
            append("Project '${project.name}' (${project.type.label}, v${project.currentVersionNumber}): ")
            append("Purpose: $purpose. ")
            append("Files (${fileRefs.size}): ${fileRefs.take(6).joinToString(", ")}. ")
            append("Completed: ${implemented.distinct().ifEmpty { listOf("None") }.joinToString(", ")}. ")
            if (pending.isNotEmpty()) {
                append("Pending: ${pending.distinct().joinToString("; ")}. ")
            }
            if (issues.isNotEmpty()) {
                append("Issues: ${issues.joinToString("; ")}. ")
            }
            append("Hosting: $hostingSummary. Verification: ${project.verificationStatus.label}.")
        }

        return ProjectInspectionReport(
            projectId = project.id,
            projectName = project.name,
            type = project.type,
            purpose = purpose,
            fileCount = fileRefs.size,
            fileReferences = fileRefs,
            implementedItems = implemented.distinct(),
            pendingItems = pending.distinct(),
            detectedIssues = issues,
            verificationStatusLabel = project.verificationStatus.label,
            hostingSummary = hostingSummary,
            summaryText = summary
        )
    }

    fun mergeAutoIntelligence(
        existing: BuildProjectIntelligence,
        purpose: String? = null,
        requirements: String? = null,
        decision: String? = null,
        modification: String? = null,
        conversationNote: String? = null,
        buildResult: String? = null
    ): BuildProjectIntelligence {
        return existing.copy(
            purpose = purpose?.trim()?.takeIf { it.isNotEmpty() } ?: existing.purpose,
            originalRequirements = requirements?.trim()?.takeIf { it.isNotEmpty() } ?: existing.originalRequirements,
            decisions = if (!decision.isNullOrBlank()) (existing.decisions + decision.trim()).distinct().takeLast(20) else existing.decisions,
            modifications = if (!modification.isNullOrBlank()) (existing.modifications + modification.trim()).takeLast(25) else existing.modifications,
            conversationHistory = if (!conversationNote.isNullOrBlank()) (existing.conversationHistory + conversationNote.trim()).takeLast(30) else existing.conversationHistory,
            lastBuildTestResult = buildResult?.trim()?.takeIf { it.isNotEmpty() } ?: existing.lastBuildTestResult
        )
    }
}

sealed interface BuildStudioVoiceIntent {
    data class InspectProject(val query: String) : BuildStudioVoiceIntent
    data class CreateWebsite(val prompt: String) : BuildStudioVoiceIntent
    data class EditWebsite(val instruction: String) : BuildStudioVoiceIntent
    data class CreateAndroidApp(val prompt: String) : BuildStudioVoiceIntent
    data class ConfirmRunLocalhost(val raw: String) : BuildStudioVoiceIntent
}

object BuildStudioVoiceCoordinator {

    fun detectVoiceIntent(
        transcript: String,
        awaitingLocalhostConfirmation: Boolean = false,
        hasActiveWebsite: Boolean = false
    ): BuildStudioVoiceIntent? {
        val raw = transcript.trim()
        val lower = raw.lowercase()
        if (lower.length < 3) return null

        val explicitChromeLocalhost = lower.contains("open website in chrome") ||
            lower.contains("run website on localhost") ||
            lower.contains("open in chrome") ||
            lower.contains("localhost par")
        val confirmAffirmative = awaitingLocalhostConfirmation && (
            lower.contains("yes, run") || lower.contains("yes run") ||
                lower.contains("haan, run") || lower.contains("haan run") ||
                lower.contains("run kar do") || lower.contains("chala do") ||
                lower == "yes" || lower == "haan" || lower == "run it"
            )
        if (explicitChromeLocalhost || confirmAffirmative) {
            return BuildStudioVoiceIntent.ConfirmRunLocalhost(raw)
        }

        if (lower.length < 6) return null

        val hasStatusVerb = lower.contains("status") || lower.contains("inspect") ||
            lower.contains("batao") || lower.contains("check karo") || lower.contains("pending")
        val hasBuildVerb = lower.contains("bana") || lower.contains("create") ||
            lower.contains("build") || lower.contains("generate")
        val hasEditVerb = lower.contains("edit") || lower.contains("change") ||
            lower.contains("update") || lower.contains("badlo") || lower.contains("patch") ||
            lower.contains("feature add") || lower.contains("add karo") || lower.contains("ismein")

        val isAndroidTarget = lower.contains("android app") || lower.contains("android project") ||
            lower.contains("compose app") || lower.contains("android zip")
        val isWebsiteTarget = lower.contains("website") || lower.contains("portfolio") ||
            lower.contains("landing page") || lower.contains("web page") || lower.contains("webpage")

        return when {
            (isWebsiteTarget || isAndroidTarget) && hasStatusVerb && !hasBuildVerb && !hasEditVerb ->
                BuildStudioVoiceIntent.InspectProject(raw)
            isAndroidTarget && hasBuildVerb ->
                BuildStudioVoiceIntent.CreateAndroidApp(raw)
            (isWebsiteTarget || (hasActiveWebsite && (lower.contains("ismein") || lower.contains("design change") || lower.contains("feature add")))) && hasEditVerb ->
                BuildStudioVoiceIntent.EditWebsite(raw)
            isWebsiteTarget && hasBuildVerb ->
                BuildStudioVoiceIntent.CreateWebsite(raw)
            else -> null
        }
    }
}
