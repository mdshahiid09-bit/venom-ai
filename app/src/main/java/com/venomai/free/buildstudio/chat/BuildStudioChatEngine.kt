package com.venomai.free.buildstudio.chat

import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.PendingFallbackSwitchPrompt
import com.venomai.free.buildstudio.storage.BuildStudioProject
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
enum class StudioChatRole { USER, ASSISTANT }

@Serializable
enum class StudioTaskStatus { PENDING, PLANNING, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }

@Serializable
enum class StudioArtifactFormat(val ext: String, val mimeType: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    ZIP("zip", "application/zip", "ZIP"),
    MARKDOWN("md", "text/markdown", "Markdown"),
    TXT("txt", "text/plain", "Text"),
    HTML("html", "text/html", "HTML"),
    CSS("css", "text/css", "CSS"),
    JS("js", "application/javascript", "JavaScript"),
    JSON("json", "application/json", "JSON"),
    XML("xml", "application/xml", "XML"),
    KOTLIN("kt", "text/plain", "Kotlin");

    companion object {
        fun fromExt(raw: String): StudioArtifactFormat {
            val clean = raw.trim().lowercase().removePrefix(".")
            return when (clean) {
                "markdown" -> MARKDOWN
                "htm" -> HTML
                "kts" -> KOTLIN
                else -> entries.firstOrNull { it.ext == clean } ?: TXT
            }
        }
    }
}

@Serializable
data class StudioTaskItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val status: StudioTaskStatus,
    val detail: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class StudioExecutionStep(
    val stage: String,
    val detail: String,
    val completed: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
)

data class StudioGeneratedArtifact(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val format: StudioArtifactFormat,
    val bytes: ByteArray,
    val previewText: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val pageCount: Int = 1,
    val validationWarning: String? = null
)

@Serializable
data class StudioArtifactMetadata(
    val id: String,
    val fileName: String,
    val format: StudioArtifactFormat,
    val sizeBytes: Int,
    val previewText: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val pageCount: Int = 1,
    val validationWarning: String? = null
)

@Serializable
data class StudioChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: StudioChatRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val providerUsed: String = "",
    val modelUsed: String = "",
    val tasks: List<StudioTaskItem> = emptyList(),
    val executionSteps: List<StudioExecutionStep> = emptyList(),
    val fileChanges: List<WorkspaceFileChange> = emptyList(),
    val commandRuns: List<WorkspaceCommandRun> = emptyList(),
    val targetProjectId: String? = null,
    val targetProjectName: String? = null,
    val artifactIds: List<String> = emptyList(),
    @kotlinx.serialization.Transient
    val artifacts: List<StudioGeneratedArtifact> = emptyList()
)

@Serializable
data class StudioConversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Studio Session",
    val target: BuildTargetType = BuildTargetType.WEBSITE,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<StudioChatMessage> = emptyList()
)

data class ZipEntryInfo(
    val path: String,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val isDirectory: Boolean
)

data class ZipInspectionResult(
    val isValid: Boolean,
    val entryCount: Int,
    val totalUncompressedBytes: Long,
    val entries: List<ZipEntryInfo>,
    val errorMessage: String? = null
)

/**
 * Pure multi-page PDF 1.4 generator & structural validator with zero Android framework dependency.
 */
object PurePdfDocumentBuilder {

    data class PdfBuildResult(
        val bytes: ByteArray,
        val pageCount: Int
    )

    fun buildSimpleTextPdf(title: String, bodyText: String): ByteArray =
        buildMultiPagePdf(title, bodyText).bytes

    fun buildMultiPagePdf(title: String, bodyText: String): PdfBuildResult {
        val wrappedLines = mutableListOf<String>()
        if (title.isNotBlank()) {
            wrappedLines.add(title.trim())
            wrappedLines.add("=".repeat(minOf(title.trim().length, 64)))
            wrappedLines.add("")
        }
        bodyText.replace("\r\n", "\n").lines().forEach { rawLine ->
            val cleaned = rawLine.trimEnd()
            if (cleaned.isEmpty()) {
                wrappedLines.add("")
            } else {
                cleaned.chunked(84).forEach { wrappedLines.add(it) }
            }
        }
        if (wrappedLines.isEmpty()) wrappedLines.add("(Empty document)")

        val linesPerPage = 44
        val pages = wrappedLines.chunked(linesPerPage).ifEmpty { listOf(listOf("(Empty)")) }

        // Object layout:
        // 1: Catalog
        // 2: Pages
        // 3: Font Helvetica
        // For each page i in 0 until pages.size:
        //   pageObj = 4 + i * 2
        //   contentObj = 4 + i * 2 + 1
        val pageObjIds = pages.indices.map { 4 + it * 2 }
        val objects = mutableListOf<String>()
        objects.add("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        objects.add("2 0 obj\n<< /Type /Pages /Kids [${pageObjIds.joinToString(" ") { "$it 0 R" }}] /Count ${pages.size} >>\nendobj\n")
        objects.add("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")

        pages.forEachIndexed { pageIdx, pageLines ->
            val pageObjId = 4 + pageIdx * 2
            val contentObjId = pageObjId + 1
            val streamContent = buildString {
                append("BT\n/F1 10 Tf\n44 760 Td\n14 TL\n")
                pageLines.forEachIndexed { idx, line ->
                    val escaped = line
                        .replace("\\", "\\\\")
                        .replace("(", "\\(")
                        .replace(")", "\\)")
                        .replace(Regex("[^\\x20-\\x7E]"), " ")
                    if (idx == 0) append("($escaped) Tj\n")
                    else append("T* ($escaped) Tj\n")
                }
                append("T* (--- Page ${pageIdx + 1} of ${pages.size} ---) Tj\n")
                append("ET\n")
            }
            val streamBytesLen = streamContent.toByteArray(Charsets.US_ASCII).size
            objects.add(
                "$pageObjId 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] " +
                    "/Resources << /Font << /F1 3 0 R >> >> /Contents $contentObjId 0 R >>\nendobj\n"
            )
            objects.add(
                "$contentObjId 0 obj\n<< /Length $streamBytesLen >>\nstream\n$streamContent\nendstream\nendobj\n"
            )
        }

        val baos = ByteArrayOutputStream()
        val header = "%PDF-1.4\n"
        baos.write(header.toByteArray(Charsets.US_ASCII))
        val offsets = mutableListOf<Int>()
        objects.forEach { obj ->
            offsets.add(baos.size())
            baos.write(obj.toByteArray(Charsets.US_ASCII))
        }
        val xrefPos = baos.size()
        val xref = buildString {
            append("xref\n0 ${objects.size + 1}\n")
            append("0000000000 65535 f \n")
            offsets.forEach { off ->
                append(String.format(java.util.Locale.US, "%010d 00000 n \n", off))
            }
            append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
            append("startxref\n$xrefPos\n%%EOF\n")
        }
        baos.write(xref.toByteArray(Charsets.US_ASCII))
        return PdfBuildResult(bytes = baos.toByteArray(), pageCount = pages.size)
    }

    fun validatePdfBytes(bytes: ByteArray): Pair<Boolean, String?> {
        if (bytes.size < 32) return false to "PDF file is empty or truncated."
        val head = String(bytes.copyOfRange(0, minOf(16, bytes.size)), Charsets.US_ASCII)
        val tail = String(bytes.copyOfRange(maxOf(0, bytes.size - 32), bytes.size), Charsets.US_ASCII)
        if (!head.startsWith("%PDF-")) return false to "Missing %PDF- header."
        if (!tail.contains("%%EOF")) return false to "Missing %%EOF trailer."
        return true to null
    }
}

object ZipArchiveInspector {
    fun inspect(bytes: ByteArray): ZipInspectionResult {
        if (bytes.isEmpty()) {
            return ZipInspectionResult(false, 0, 0L, emptyList(), "ZIP archive is empty.")
        }
        return try {
            val entries = mutableListOf<ZipEntryInfo>()
            var totalBytes = 0L
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val data = if (!entry.isDirectory) zis.readBytes() else ByteArray(0)
                    val len = data.size.toLong()
                    totalBytes += len
                    entries.add(
                        ZipEntryInfo(
                            path = entry.name,
                            sizeBytes = len,
                            compressedBytes = maxOf(0L, entry.compressedSize),
                            isDirectory = entry.isDirectory
                        )
                    )
                    entry = zis.nextEntry
                }
            }
            if (entries.isEmpty()) {
                ZipInspectionResult(false, 0, 0L, emptyList(), "ZIP archive contains 0 entries.")
            } else {
                ZipInspectionResult(true, entries.size, totalBytes, entries)
            }
        } catch (e: Exception) {
            ZipInspectionResult(false, 0, 0L, emptyList(), e.message ?: "Invalid ZIP archive.")
        }
    }
}

class StudioConversationRepository(
    private val workspaceDir: File
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val conversationsFile = File(workspaceDir, "studio_conversations.json")
    private val artifactsDir = File(workspaceDir, "studio_artifacts")
    private val artifactsMetaFile = File(workspaceDir, "studio_artifacts_meta.json")

    init {
        if (!workspaceDir.exists()) workspaceDir.mkdirs()
        if (!artifactsDir.exists()) artifactsDir.mkdirs()
    }

    @Synchronized
    fun loadConversations(): List<StudioConversation> {
        if (!conversationsFile.exists()) return emptyList()
        return try {
            val raw = conversationsFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList()
            else {
                val metaMap = loadArtifactMetaMap()
                json.decodeFromString<List<StudioConversation>>(raw)
                    .sortedByDescending { it.updatedAtMs }
                    .map { conv ->
                        conv.copy(
                            messages = conv.messages.map { msg ->
                                msg.copy(
                                    artifacts = msg.artifactIds.mapNotNull { id ->
                                        val meta = metaMap[id] ?: return@mapNotNull null
                                        val file = File(artifactsDir, "${id}_${meta.fileName.replace('/', '_')}")
                                        if (!file.exists()) return@mapNotNull null
                                        StudioGeneratedArtifact(
                                            id = meta.id,
                                            fileName = meta.fileName,
                                            format = meta.format,
                                            bytes = file.readBytes(),
                                            previewText = meta.previewText,
                                            createdAtMs = meta.createdAtMs,
                                            pageCount = meta.pageCount,
                                            validationWarning = meta.validationWarning
                                        )
                                    }
                                )
                            }
                        )
                    }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveConversations(conversations: List<StudioConversation>) {
        conversationsFile.writeText(json.encodeToString(conversations.take(40)), Charsets.UTF_8)
    }

    @Synchronized
    fun saveArtifact(artifact: StudioGeneratedArtifact) {
        val safeFile = File(artifactsDir, "${artifact.id}_${artifact.fileName.replace('/', '_')}")
        safeFile.writeBytes(artifact.bytes)
        val map = loadArtifactMetaMap().toMutableMap()
        map[artifact.id] = StudioArtifactMetadata(
            id = artifact.id,
            fileName = artifact.fileName,
            format = artifact.format,
            sizeBytes = artifact.bytes.size,
            previewText = artifact.previewText,
            createdAtMs = artifact.createdAtMs,
            pageCount = artifact.pageCount,
            validationWarning = artifact.validationWarning
        )
        artifactsMetaFile.writeText(json.encodeToString(map), Charsets.UTF_8)
    }

    @Synchronized
    fun updateArtifactContent(artifactId: String, newBytes: ByteArray, newPreview: String, pageCount: Int = 1): StudioGeneratedArtifact? {
        val map = loadArtifactMetaMap().toMutableMap()
        val meta = map[artifactId] ?: return null
        val safeFile = File(artifactsDir, "${meta.id}_${meta.fileName.replace('/', '_')}")
        safeFile.writeBytes(newBytes)
        val updatedMeta = meta.copy(
            sizeBytes = newBytes.size,
            previewText = newPreview.take(400),
            pageCount = pageCount
        )
        map[artifactId] = updatedMeta
        artifactsMetaFile.writeText(json.encodeToString(map), Charsets.UTF_8)
        return StudioGeneratedArtifact(
            id = updatedMeta.id,
            fileName = updatedMeta.fileName,
            format = updatedMeta.format,
            bytes = newBytes,
            previewText = updatedMeta.previewText,
            createdAtMs = updatedMeta.createdAtMs,
            pageCount = updatedMeta.pageCount,
            validationWarning = updatedMeta.validationWarning
        )
    }

    @Synchronized
    fun renameArtifact(artifactId: String, newFileName: String): StudioGeneratedArtifact? {
        val clean = newFileName.trim().replace("..", "").replace("/", "_")
        if (clean.isEmpty()) return null
        val map = loadArtifactMetaMap().toMutableMap()
        val meta = map[artifactId] ?: return null
        val oldFile = File(artifactsDir, "${meta.id}_${meta.fileName.replace('/', '_')}")
        val newFile = File(artifactsDir, "${meta.id}_$clean")
        val bytes = if (oldFile.exists()) oldFile.readBytes() else return null
        newFile.writeBytes(bytes)
        if (oldFile != newFile) oldFile.delete()
        val fmt = StudioArtifactFormat.fromExt(clean.substringAfterLast('.', meta.format.ext))
        val updatedMeta = meta.copy(fileName = clean, format = fmt)
        map[artifactId] = updatedMeta
        artifactsMetaFile.writeText(json.encodeToString(map), Charsets.UTF_8)
        return StudioGeneratedArtifact(
            id = updatedMeta.id,
            fileName = updatedMeta.fileName,
            format = updatedMeta.format,
            bytes = bytes,
            previewText = updatedMeta.previewText,
            createdAtMs = updatedMeta.createdAtMs,
            pageCount = updatedMeta.pageCount,
            validationWarning = updatedMeta.validationWarning
        )
    }

    @Synchronized
    fun deleteArtifact(artifactId: String): Boolean {
        val map = loadArtifactMetaMap().toMutableMap()
        val meta = map.remove(artifactId) ?: return false
        File(artifactsDir, "${meta.id}_${meta.fileName.replace('/', '_')}").delete()
        artifactsMetaFile.writeText(json.encodeToString(map), Charsets.UTF_8)
        return true
    }

    private fun loadArtifactMetaMap(): Map<String, StudioArtifactMetadata> {
        if (!artifactsMetaFile.exists()) return emptyMap()
        return try {
            val raw = artifactsMetaFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyMap() else json.decodeFromString(raw)
        } catch (_: Exception) {
            emptyMap()
        }
    }
}

class BuildStudioChatEngine(
    private val fallbackExecutor: BuildStudioFallbackExecutor
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun buildChatSystemPrompt(
        target: BuildTargetType,
        activeProject: BuildStudioProject? = null,
        projectFiles: Map<String, String> = emptyMap(),
        allProjects: List<BuildStudioProject> = emptyList(),
        conversationHistory: List<StudioChatMessage> = emptyList()
    ): String {
        val inventorySection = if (allProjects.isNotEmpty()) {
            val rows = allProjects.take(20).joinToString("\n") { p ->
                "- ${p.name} [${p.type.label}] v${p.currentVersionNumber} (folder: ${p.folder})"
            }
            "\nALL EXISTING STUDIO PROJECTS (${allProjects.size}):\n$rows\n"
        } else "\nALL EXISTING STUDIO PROJECTS: None yet.\n"

        val projectSection = if (activeProject != null) {
            val fileList = projectFiles.entries.take(12).joinToString("\n") { (name, content) ->
                "--- FILE: $name (${content.length} chars) ---\n${content.take(1400)}"
            }
            "\nACTIVE WORKSPACE PROJECT: '${activeProject.name}' (${activeProject.type.label}, v${activeProject.currentVersionNumber})\n" +
                "Purpose: ${activeProject.intelligence.purpose.ifBlank { "Unspecified" }}\n" +
                "Existing Files (${projectFiles.size}): ${projectFiles.keys.sorted().joinToString(", ")}\n" +
                "CLAUDE/GEMINI OUTPUT QUALITY RULE: Write clear, structured, helpful explanations in \"reply\" with clean Markdown headings, bullet points, and concise summaries of what you built or changed. For websites, ALWAYS output complete, visually polished, responsive, interactive HTML/CSS/JS with zero placeholders or broken links.\n" +
            "INCREMENTAL EDITING & RENAME RULE: Inspect existing files below and emit \"operations\" with action \"create\", \"update\", \"rename\" (include \"path\" and \"newPath\"), or \"delete\" for ONLY the files that need changes. NEVER regenerate untouched files!\n" +
                "Files:\n$fileList\n"
        } else {
            "\nNO WORKSPACE SELECTED: If the user asks to create a new project/app/website, emit \"projectAction\": {\"action\":\"create_project\",\"name\":\"Project Name\",\"type\":\"WEBSITE|ANDROID_APP\",\"folder\":\"General\"} and put all project files inside \"files\" (or \"operations\"). If the user refers to one of ALL EXISTING STUDIO PROJECTS above, set \"targetProjectName\" to its exact name and emit incremental \"operations\".\n"
        }

        val recentTurns = conversationHistory.takeLast(6).joinToString("\n") { m ->
            "${m.role.name}: ${m.text.take(400)}"
        }
        val historySection = if (recentTurns.isNotBlank()) "\nRECENT CONVERSATION:\n$recentTurns\n" else ""

        return """
            You are Venom Build Studio's Senior Software Engineer & Autonomous Coding Agent (${target.label}).
            CRITICAL QUALITY RULES:
            1. NEVER return generic placeholders, stub headings, "TODO", "sample text", or superficial summaries.
            2. Fulfill the exact user request with complete, production-grade code, real architecture, real examples, error handling, and thorough documentation.
            3. Supported file formats: .md, .txt, .pdf, .zip, .html, .css, .js, .jsx, .ts, .tsx, .json, .xml, .kt, .py.
            3b. REACT 18+ & MASTER-PLAN FIDELITY (ZERO FAKE/DUMMY DEMOS):
            - NEVER build generic dummy/placeholder/demo templates (no Lorem Ipsum, no fake 'PulseFlow' or 'Sample App', no dead buttons, no stub cards).
            - Build the EXACT real website/application described in the user's Master Plan and requirements: preserve their exact brand name, pages/sections, domain content, workflows, color system, typography, and real interactive logic (React 18 useState/useEffect/useMemo, localStorage persistence, working search/filters/cart/forms/modals/navigation/calculations).
            - For React 18+ projects, create a clean modular workspace (index.html, package.json with React 18 + Vite scripts, src/styles.css, src/App.jsx, and modular src/components/* if needed).
            - Always ensure index.html runs directly in Android WebView Live Preview AND Chrome out-of-the-box: load React 18 UMD (`https://unpkg.com/react@18/umd/react.production.min.js`), ReactDOM 18 UMD (`https://unpkg.com/react-dom@18/umd/react-dom.production.min.js`), and Babel Standalone (`https://unpkg.com/@babel/standalone/babel.min.js`), link `src/styles.css`, and mount `<App />` with `ReactDOM.createRoot(document.getElementById('root')).render(<App />)`. Never rely on npm install to preview.
            3c. ACTIVE TERMINAL USAGE: Always include 1-2 real verification commands in "commands" (e.g. "ls -la", "tree", or checking created files) so the integrated terminal actively verifies the workspace. Never fabricate command output.
            4. If creating Markdown (.md), output genuine rich Markdown (headings, tables, fenced code blocks, checklists, links) — NEVER strip Markdown into plain text.
            5. When returning generated files or modifying the persistent workspace, return a single valid JSON object:
            {
              "plan": ["Understand requirements", "Inspect workspace", "Apply incremental edits & verify"],
              "reply": "Clear technical explanation of what was built/modified and verification results.",
              "tasks": ["Concrete completed step 1", "Concrete completed step 2"],
              "operations": [
                { "action": "create|edit|patch|rename|delete", "path": "relative/path.md", "search": "optional exact snippet to replace", "replace": "new snippet", "content": "full content for create/edit", "newPath": "target path for rename" }
              ],
              "commands": ["optional shell or python3 verification command inside workspace"],
              "files": {
                "standalone_filename.md": "Use 'files' when creating standalone downloadable artifacts (outside workspace) or in addition to operations"
              },
              "exportZip": false,
              "packageAsZip": false,
              "zipName": "optional-bundle.zip"
            }
            If the user is only asking a technical question (not asking to generate or modify files), you may reply directly in rich Markdown without wrapping in JSON.
            $inventorySection$projectSection$historySection
        """.trimIndent()
    }

    suspend fun sendStudioChat(
        config: BuildStudioAiConfigStorage,
        target: BuildTargetType,
        userPrompt: String,
        activeProject: BuildStudioProject? = null,
        projectFiles: Map<String, String> = emptyMap(),
        allProjects: List<BuildStudioProject> = emptyList(),
        projectRepository: BuildStudioProjectRepository? = null,
        history: List<StudioChatMessage> = emptyList(),
        onStageUpdate: ((List<StudioExecutionStep>) -> Unit)? = null,
        onConfirmFallbackSwitch: (suspend (PendingFallbackSwitchPrompt) -> Boolean)? = null,
        onCommandExecuted: ((WorkspaceCommandRun) -> Unit)? = null
    ): StudioChatMessage {
        val steps = mutableListOf(
            StudioExecutionStep("Understand Request", "Target: ${target.label} | Prompt: ${userPrompt.take(80)}"),
            StudioExecutionStep("Plan Execution", if (activeProject != null) "Inspecting '${activeProject.name}' (${projectFiles.size} files)" else "Checking ${allProjects.size} existing project(s)", completed = false)
        )
        onStageUpdate?.invoke(steps.toList())

        val aiOutcome = fallbackExecutor.executeInference(
            config = config,
            target = target,
            prompt = userPrompt,
            systemPrompt = buildChatSystemPrompt(target, activeProject, projectFiles, allProjects, history),
            projectId = activeProject?.id,
            onConfirmFallbackSwitch = onConfirmFallbackSwitch
        )

        if (!aiOutcome.success || aiOutcome.responseText.isNullOrBlank()) {
            steps[steps.lastIndex] = steps.last().copy(completed = false)
            steps.add(StudioExecutionStep("Failed", aiOutcome.errorSummary ?: "Provider request failed.", completed = false))
            onStageUpdate?.invoke(steps.toList())
            return StudioChatMessage(
                role = StudioChatRole.ASSISTANT,
                text = aiOutcome.errorSummary ?: "Build Studio provider failed.",
                tasks = listOf(
                    StudioTaskItem(
                        title = "Execute ${target.shortLabel} AI Pipeline",
                        status = StudioTaskStatus.FAILED,
                        detail = aiOutcome.errorSummary.orEmpty()
                    )
                ),
                executionSteps = steps
            )
        }

        steps[steps.lastIndex] = steps.last().copy(completed = true)
        steps.add(StudioExecutionStep("Verify Output", "Validating generated content & file formats...", completed = false))
        onStageUpdate?.invoke(steps.toList())

        val parsed = parseStructuredStudioReply(aiOutcome.responseText)
        val artifacts = mutableListOf<StudioGeneratedArtifact>()
        val zipFiles = linkedMapOf<String, ByteArray>()
        val fileChanges = mutableListOf<WorkspaceFileChange>()
        val commandRuns = mutableListOf<WorkspaceCommandRun>()
        var extraReplyNote = ""

        // 0. Resolve or auto-create persistent project in BuildStudioProjectRepository
        var resolvedProject = activeProject
        if (resolvedProject == null && projectRepository != null) {
            if (parsed.targetProjectName.isNotBlank()) {
                resolvedProject = allProjects.firstOrNull {
                    it.name.equals(parsed.targetProjectName, ignoreCase = true)
                }
            }
            val shouldCreateProject = parsed.createProjectName.isNotBlank() ||
                (resolvedProject == null && (parsed.operations.isNotEmpty() || parsed.files.keys.any {
                    it.endsWith(".html", true) || it.endsWith(".kt", true) || it.endsWith(".js", true) || it.endsWith(".css", true)
                }))
            if (shouldCreateProject) {
                val projName = parsed.createProjectName.ifBlank {
                    "Studio ${target.shortLabel} ${System.currentTimeMillis() % 1000}"
                }
                val projType = if (parsed.createProjectType.equals("ANDROID_APP", true) || target == BuildTargetType.ANDROID) {
                    com.venomai.free.buildstudio.storage.BuildProjectType.ANDROID_APP
                } else {
                    com.venomai.free.buildstudio.storage.BuildProjectType.WEBSITE
                }
                val seedFiles = linkedMapOf<String, String>()
                parsed.files.forEach { (k, v) -> if (!k.endsWith(".pdf", true)) seedFiles[k] = v }
                parsed.operations.forEach { op ->
                    if ((op.action.equals("create", true) || op.action.equals("write", true)) && op.content.isNotBlank()) {
                        seedFiles[op.path] = op.content
                    }
                }
                if (seedFiles.isNotEmpty()) {
                    val saveRes = projectRepository.saveProject(
                        name = projName,
                        type = projType,
                        files = seedFiles,
                        folder = parsed.createProjectFolder.ifBlank { "General" },
                        promptSummary = userPrompt,
                        providerUsed = aiOutcome.finalProvider?.displayName.orEmpty(),
                        modelUsed = aiOutcome.finalModelId.orEmpty(),
                        allowOverwrite = false
                    )
                    if (saveRes is com.venomai.free.buildstudio.storage.ProjectSaveResult.Success) {
                        resolvedProject = saveRes.project
                        seedFiles.keys.forEach { p ->
                            fileChanges.add(WorkspaceFileChange(WorkspaceFileAction.CREATE, p, "Created in project '${saveRes.project.name}'"))
                        }
                    }
                }
            }
        }

        // 1. Apply incremental workspace operations if a persistent project & repository exist
        val effectiveOps = if (resolvedProject != null && activeProject != null && parsed.operations.isEmpty() && parsed.files.isNotEmpty()) {
            parsed.files.filterKeys { !it.endsWith(".pdf", true) }.map { (k, v) ->
                WorkspaceFileOperation(action = "create", path = k, content = v)
            }
        } else {
            parsed.operations
        }
        if (resolvedProject != null && projectRepository != null && effectiveOps.isNotEmpty() &&
            !(activeProject == null && fileChanges.isNotEmpty())
        ) {
            steps.add(StudioExecutionStep("Apply Workspace Edits", "Applying ${effectiveOps.size} incremental operation(s) to '${resolvedProject.name}'...", completed = false))
            onStageUpdate?.invoke(steps.toList())
            val mutation = WorkspacePatchAndCommandEngine.applyIncrementalOperations(
                projectId = resolvedProject.id,
                operations = effectiveOps,
                repository = projectRepository,
                providerUsed = aiOutcome.finalProvider?.displayName.orEmpty(),
                modelUsed = aiOutcome.finalModelId.orEmpty(),
                promptSummary = userPrompt
            )
            fileChanges.addAll(mutation.fileChanges)
            if (!mutation.success) {
                steps[steps.lastIndex] = steps.last().copy(completed = false, detail = mutation.errorMessage ?: "Rolled back")
                extraReplyNote += "\n\n**Workspace Rollback Notice:** ${mutation.errorMessage}" +
                    if (mutation.rolledBack) " Previous checkpoint was automatically restored." else ""
            } else {
                steps[steps.lastIndex] = steps.last().copy(completed = true, detail = mutation.validationSummary)
                mutation.fileChanges.forEach { ch ->
                    val targetPath = ch.path.substringAfter("-> ").trim()
                    val updatedBody = mutation.updatedFiles[targetPath]
                    if (updatedBody != null && ch.action != WorkspaceFileAction.DELETE) {
                        val fmt = StudioArtifactFormat.fromExt(targetPath.substringAfterLast('.', "txt"))
                        artifacts.add(
                            StudioGeneratedArtifact(
                                fileName = targetPath.substringAfterLast('/'),
                                format = fmt,
                                bytes = updatedBody.toByteArray(Charsets.UTF_8),
                                previewText = updatedBody.take(400)
                            )
                        )
                    }
                }
            }
        }

        // 2. Execute any requested workspace commands (sh / python3) in the project directory
        if (resolvedProject != null && projectRepository != null && parsed.commands.isNotEmpty()) {
            val wsDir = projectRepository.getWorkspaceDirectory(resolvedProject.id)
            parsed.commands.take(4).forEach { cmd ->
                steps.add(StudioExecutionStep("Run Command", cmd, completed = false))
                onStageUpdate?.invoke(steps.toList())
                val run = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(wsDir, cmd)
                commandRuns.add(run)
                onCommandExecuted?.invoke(run)
                steps[steps.lastIndex] = steps.last().copy(completed = run.exitCode == 0, detail = "exit=${run.exitCode} (${run.durationMs}ms)")
            }
        }

        // 3. Process standalone / exported files
        parsed.files.forEach { (rawName, content) ->
            val ext = rawName.substringAfterLast('.', "txt")
            val format = StudioArtifactFormat.fromExt(ext)
            var pageCount = 1
            var warning: String? = null
            val bytes = when (format) {
                StudioArtifactFormat.PDF -> {
                    val pdf = PurePdfDocumentBuilder.buildMultiPagePdf(rawName, content)
                    pageCount = pdf.pageCount
                    val (validPdf, err) = PurePdfDocumentBuilder.validatePdfBytes(pdf.bytes)
                    if (!validPdf) warning = err
                    pdf.bytes
                }
                else -> content.toByteArray(Charsets.UTF_8)
            }
            if (content.trim().length < 25) {
                warning = "Generated content is unusually short (${content.trim().length} chars)."
            }
            if (format != StudioArtifactFormat.ZIP) {
                artifacts.add(
                    StudioGeneratedArtifact(
                        fileName = rawName,
                        format = format,
                        bytes = bytes,
                        previewText = content.take(400),
                        pageCount = pageCount,
                        validationWarning = warning
                    )
                )
                zipFiles[rawName] = bytes
            }
        }

        // 4. Export updated workspace ZIP if requested or if project originated from ZIP import
        val wantsWorkspaceZip = resolvedProject != null && projectRepository != null &&
            (parsed.exportZip || parsed.packageAsZip || resolvedProject.tags.contains("zip-import") || userPrompt.lowercase().contains("zip"))
        if (wantsWorkspaceZip && resolvedProject != null && projectRepository != null && fileChanges.isNotEmpty()) {
            val wsZipBytes = projectRepository.exportProjectAsVerifiedZip(resolvedProject.id)
            if (wsZipBytes != null) {
                val insp = ZipArchiveInspector.inspect(wsZipBytes)
                if (insp.isValid) {
                    val zipName = parsed.zipName.ifBlank { "${resolvedProject.name.lowercase().replace(Regex("[^a-z0-9-]+"), "-")}-updated.zip" }
                    artifacts.add(
                        0,
                        StudioGeneratedArtifact(
                            fileName = zipName,
                            format = StudioArtifactFormat.ZIP,
                            bytes = wsZipBytes,
                            previewText = "Updated workspace ZIP (${insp.entryCount} files, ${wsZipBytes.size} bytes)"
                        )
                    )
                }
            }
        } else if ((parsed.packageAsZip || userPrompt.lowercase().contains(".zip") || userPrompt.lowercase().contains("zip")) && zipFiles.isNotEmpty()) {
            val zBaos = ByteArrayOutputStream()
            ZipOutputStream(zBaos).use { zos ->
                zipFiles.forEach { (name, bytes) ->
                    zos.putNextEntry(ZipEntry(name.trimStart('/')))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
            val zipBytes = zBaos.toByteArray()
            val inspection = ZipArchiveInspector.inspect(zipBytes)
            val zName = parsed.zipName.ifBlank { "build-studio-artifacts.zip" }
            if (inspection.isValid) {
                artifacts.add(
                    0,
                    StudioGeneratedArtifact(
                        fileName = zName,
                        format = StudioArtifactFormat.ZIP,
                        bytes = zipBytes,
                        previewText = "Verified ZIP (${inspection.entryCount} files): ${zipFiles.keys.joinToString(", ")}",
                        validationWarning = null
                    )
                )
            } else {
                steps.add(StudioExecutionStep("ZIP Validation Failed", inspection.errorMessage ?: "Empty or invalid ZIP", completed = false))
            }
        }

        steps[steps.lastIndex] = steps.last().copy(
            completed = true,
            detail = "Verified ${artifacts.size} artifact(s) via ${aiOutcome.finalProvider?.displayName ?: "Provider"}"
        )
        onStageUpdate?.invoke(steps.toList())

        val tasks = (parsed.plan + parsed.tasks).distinct().map {
            StudioTaskItem(title = it, status = StudioTaskStatus.COMPLETED)
        }.ifEmpty {
            listOf(
                StudioTaskItem(
                    title = "Completed via ${aiOutcome.finalProvider?.displayName ?: "Provider"}",
                    status = StudioTaskStatus.COMPLETED,
                    detail = if (artifacts.isNotEmpty()) "${artifacts.size} verified file(s)" else "Response ready"
                )
            )
        }

        return StudioChatMessage(
            role = StudioChatRole.ASSISTANT,
            text = parsed.reply + extraReplyNote,
            providerUsed = aiOutcome.finalProvider?.displayName.orEmpty(),
            modelUsed = aiOutcome.finalModelId.orEmpty(),
            tasks = tasks,
            executionSteps = steps,
            fileChanges = fileChanges,
            commandRuns = commandRuns,
            targetProjectId = resolvedProject?.id,
            targetProjectName = resolvedProject?.name,
            artifactIds = artifacts.map { it.id },
            artifacts = artifacts
        )
    }

    private data class ParsedStudioReply(
        val plan: List<String>,
        val reply: String,
        val tasks: List<String>,
        val operations: List<WorkspaceFileOperation>,
        val commands: List<String>,
        val files: Map<String, String>,
        val exportZip: Boolean,
        val packageAsZip: Boolean,
        val zipName: String,
        val targetProjectName: String = "",
        val createProjectName: String = "",
        val createProjectType: String = "",
        val createProjectFolder: String = ""
    )

    private fun parseStructuredStudioReply(raw: String): ParsedStudioReply {
        var cleaned = raw.trim()
        val fenceRegex = Regex("^```(?:json)?\\s*([\\s\\S]*?)\\s*```$", RegexOption.IGNORE_CASE)
        fenceRegex.find(cleaned)?.let { cleaned = it.groupValues[1].trim() }
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start >= 0 && end > start) {
            try {
                val obj = json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject
                val reply = obj["reply"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (reply.isNotEmpty() || obj.containsKey("files") || obj.containsKey("operations") || obj.containsKey("projectAction")) {
                    val filesMap = linkedMapOf<String, String>()
                    obj["files"]?.jsonObject?.forEach { (k, v) ->
                        val fn = k.trim().trimStart('/').replace("..", "")
                        val body = v.jsonPrimitive.contentOrNull
                        if (fn.isNotEmpty() && body != null) filesMap[fn] = body
                    }
                    val opsList = (obj["operations"] as? JsonArray)?.mapNotNull { el ->
                        try {
                            val o = el.jsonObject
                            val action = o["action"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val path = o["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            if (action.isNotBlank() && path.isNotBlank()) {
                                WorkspaceFileOperation(
                                    action = action,
                                    path = path,
                                    content = o["content"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    search = o["search"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    replace = o["replace"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    newPath = o["newPath"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                )
                            } else null
                        } catch (_: Exception) { null }
                    }.orEmpty()
                    val cmdsList = (obj["commands"] as? JsonArray)?.mapNotNull {
                        it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
                    }.orEmpty()
                    val tasksList = (obj["tasks"] as? JsonArray)?.mapNotNull {
                        it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
                    }.orEmpty()
                    val planList = (obj["plan"] as? JsonArray)?.mapNotNull {
                        it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
                    }.orEmpty()
                    val expZip = obj["exportZip"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
                    val pkgZip = obj["packageAsZip"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
                    val zipName = obj["zipName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val targetProjName = obj["targetProjectName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val projActionObj = try { obj["projectAction"]?.jsonObject } catch (_: Exception) { null }
                    val createProjName = if (projActionObj?.get("action")?.jsonPrimitive?.contentOrNull?.equals("create_project", true) == true) {
                        projActionObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    } else ""
                    val createProjType = projActionObj?.get("type")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val createProjFolder = projActionObj?.get("folder")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    return ParsedStudioReply(
                        plan = planList,
                        reply = reply.ifBlank { "Applied ${opsList.size} workspace operation(s) & generated ${filesMap.size} file(s)." },
                        tasks = tasksList,
                        operations = opsList,
                        commands = cmdsList,
                        files = filesMap,
                        exportZip = expZip,
                        packageAsZip = pkgZip,
                        zipName = zipName,
                        targetProjectName = targetProjName,
                        createProjectName = createProjName,
                        createProjectType = createProjType,
                        createProjectFolder = createProjFolder
                    )
                }
            } catch (_: Exception) {
                // Fall back to rich Markdown reply
            }
        }
        return ParsedStudioReply(emptyList(), raw.trim(), emptyList(), emptyList(), emptyList(), emptyMap(), false, false, "")
    }
}
