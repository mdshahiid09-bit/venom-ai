package com.venomai.free.buildstudio.chat

import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.PendingFallbackSwitchPrompt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class StudioChatRole { USER, ASSISTANT }

enum class StudioTaskStatus { IN_PROGRESS, COMPLETED, FAILED }

enum class StudioArtifactFormat(val ext: String, val mimeType: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    ZIP("zip", "application/zip", "ZIP"),
    MARKDOWN("md", "text/markdown", "Markdown"),
    TXT("txt", "text/plain", "Text"),
    HTML("html", "text/html", "HTML"),
    JSON("json", "application/json", "JSON"),
    KOTLIN("kt", "text/plain", "Kotlin");

    companion object {
        fun fromExt(raw: String): StudioArtifactFormat {
            val clean = raw.trim().lowercase().removePrefix(".")
            return entries.firstOrNull { it.ext == clean } ?: TXT
        }
    }
}

data class StudioTaskItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val status: StudioTaskStatus,
    val detail: String = ""
)

data class StudioGeneratedArtifact(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val format: StudioArtifactFormat,
    val bytes: ByteArray,
    val previewText: String
)

data class StudioChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: StudioChatRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val providerUsed: String = "",
    val modelUsed: String = "",
    val tasks: List<StudioTaskItem> = emptyList(),
    val artifacts: List<StudioGeneratedArtifact> = emptyList()
)

object PurePdfDocumentBuilder {
    /**
     * Builds a valid multi-line PDF 1.4 document with zero Android framework dependency
     * so PDF generation works identically in unit tests and on Android devices.
     */
    fun buildSimpleTextPdf(title: String, bodyText: String): ByteArray {
        val lines = (listOf(title, "") + bodyText.replace("\r\n", "\n").lines())
            .flatMap { line ->
                if (line.length <= 82) listOf(line)
                else line.chunked(82)
            }
            .take(45)

        val streamContent = buildString {
            append("BT\n/F1 11 Tf\n48 760 Td\n15 TL\n")
            lines.forEachIndexed { idx, l ->
                val escaped = l
                    .replace("\\", "\\\\")
                    .replace("(", "\\(")
                    .replace(")", "\\)")
                    .replace(Regex("[^\\x20-\\x7E]"), " ")
                if (idx == 0) {
                    append("($escaped) Tj\n")
                } else {
                    append("T* ($escaped) Tj\n")
                }
            }
            append("ET\n")
        }

        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n",
            "4 0 obj\n<< /Length ${streamContent.toByteArray(Charsets.US_ASCII).size} >>\nstream\n${streamContent}endstream\nendobj\n",
            "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n"
        )

        val baos = ByteArrayOutputStream()
        baos.write("%PDF-1.4\n".toByteArray(Charsets.US_ASCII))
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
        return baos.toByteArray()
    }
}

class BuildStudioChatEngine(
    private val fallbackExecutor: BuildStudioFallbackExecutor
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun buildChatSystemPrompt(target: BuildTargetType): String {
        return """
            You are Venom Build Studio's Coding & File Agent (${target.label}).
            You generate real code, technical plans, documentation, and downloadable files (.pdf, .zip, .md, .txt, .html, .json, .kt).
            Return a JSON object if creating files, OR concise technical text:
            {
              "reply": "Clear explanation of completed tasks and generated files",
              "tasks": ["Step 1 completed", "Step 2 completed"],
              "files": {
                "notes.md": "# Title\n...",
                "report.pdf": "Plain text content to render into PDF",
                "summary.txt": "..."
              }
            }
            If the user asks for a .zip bundle of multiple files, include `"packageAsZip": true` and `"zipName": "bundle.zip"`.
        """.trimIndent()
    }

    suspend fun sendStudioChat(
        config: BuildStudioAiConfigStorage,
        target: BuildTargetType,
        userPrompt: String,
        projectId: String? = null,
        onConfirmFallbackSwitch: (suspend (PendingFallbackSwitchPrompt) -> Boolean)? = null
    ): StudioChatMessage {
        val aiOutcome = fallbackExecutor.executeInference(
            config = config,
            target = target,
            prompt = userPrompt,
            systemPrompt = buildChatSystemPrompt(target),
            projectId = projectId,
            onConfirmFallbackSwitch = onConfirmFallbackSwitch
        )

        if (!aiOutcome.success || aiOutcome.responseText.isNullOrBlank()) {
            return StudioChatMessage(
                role = StudioChatRole.ASSISTANT,
                text = aiOutcome.errorSummary ?: "Build Studio provider failed.",
                tasks = listOf(
                    StudioTaskItem(
                        title = "Execute ${target.shortLabel} AI Pipeline",
                        status = StudioTaskStatus.FAILED,
                        detail = aiOutcome.errorSummary.orEmpty()
                    )
                )
            )
        }

        val parsed = parseStructuredStudioReply(aiOutcome.responseText)
        val artifacts = mutableListOf<StudioGeneratedArtifact>()
        val zipFiles = linkedMapOf<String, ByteArray>()

        parsed.files.forEach { (rawName, content) ->
            val ext = rawName.substringAfterLast('.', "txt")
            val format = StudioArtifactFormat.fromExt(ext)
            val bytes = when (format) {
                StudioArtifactFormat.PDF -> PurePdfDocumentBuilder.buildSimpleTextPdf(rawName, content)
                else -> content.toByteArray(Charsets.UTF_8)
            }
            if (format != StudioArtifactFormat.ZIP) {
                artifacts.add(
                    StudioGeneratedArtifact(
                        fileName = rawName,
                        format = format,
                        bytes = bytes,
                        previewText = content.take(400)
                    )
                )
                zipFiles[rawName] = bytes
            }
        }

        if ((parsed.packageAsZip || userPrompt.lowercase().contains(".zip") || userPrompt.lowercase().contains("zip")) && zipFiles.isNotEmpty()) {
            val zBaos = ByteArrayOutputStream()
            ZipOutputStream(zBaos).use { zos ->
                zipFiles.forEach { (name, bytes) ->
                    zos.putNextEntry(ZipEntry(name.trimStart('/')))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
            val zName = parsed.zipName.ifBlank { "build-studio-artifacts.zip" }
            artifacts.add(
                0,
                StudioGeneratedArtifact(
                    fileName = zName,
                    format = StudioArtifactFormat.ZIP,
                    bytes = zBaos.toByteArray(),
                    previewText = "ZIP archive containing ${zipFiles.keys.joinToString(", ")}"
                )
            )
        }

        val tasks = parsed.tasks.map {
            StudioTaskItem(title = it, status = StudioTaskStatus.COMPLETED)
        }.ifEmpty {
            listOf(
                StudioTaskItem(
                    title = "Completed via ${aiOutcome.finalProvider?.displayName ?: "Provider"}",
                    status = StudioTaskStatus.COMPLETED,
                    detail = if (artifacts.isNotEmpty()) "${artifacts.size} file(s) built" else ""
                )
            )
        }

        return StudioChatMessage(
            role = StudioChatRole.ASSISTANT,
            text = parsed.reply,
            providerUsed = aiOutcome.finalProvider?.displayName.orEmpty(),
            modelUsed = aiOutcome.finalModelId.orEmpty(),
            tasks = tasks,
            artifacts = artifacts
        )
    }

    private data class ParsedStudioReply(
        val reply: String,
        val tasks: List<String>,
        val files: Map<String, String>,
        val packageAsZip: Boolean,
        val zipName: String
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
                if (reply.isNotEmpty() || obj.containsKey("files")) {
                    val filesMap = linkedMapOf<String, String>()
                    obj["files"]?.jsonObject?.forEach { (k, v) ->
                        val fn = k.trim().trimStart('/').replace("..", "")
                        val body = v.jsonPrimitive.contentOrNull
                        if (fn.isNotEmpty() && body != null) filesMap[fn] = body
                    }
                    val tasksList = try {
                        obj["tasks"]?.let { el ->
                            kotlinx.serialization.json.JsonArray(emptyList())
                            (el as? kotlinx.serialization.json.JsonArray)?.mapNotNull {
                                it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
                            }
                        }.orEmpty()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val pkgZip = obj["packageAsZip"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
                    val zipName = obj["zipName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    return ParsedStudioReply(
                        reply = reply.ifBlank { "Generated ${filesMap.size} file(s)." },
                        tasks = tasksList,
                        files = filesMap,
                        packageAsZip = pkgZip,
                        zipName = zipName
                    )
                }
            } catch (_: Exception) {
                // Fall back to plain text reply
            }
        }
        return ParsedStudioReply(raw.trim(), emptyList(), emptyMap(), false, "")
    }
}
