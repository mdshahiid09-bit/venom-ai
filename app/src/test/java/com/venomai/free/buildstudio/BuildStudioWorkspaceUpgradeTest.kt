package com.venomai.free.buildstudio

import com.venomai.free.buildstudio.chat.BuildStudioChatEngine
import com.venomai.free.buildstudio.chat.BuildStudioTaskEngine
import com.venomai.free.buildstudio.chat.PurePdfDocumentBuilder
import com.venomai.free.buildstudio.chat.StudioArtifactFormat
import com.venomai.free.buildstudio.chat.StudioChatMessage
import com.venomai.free.buildstudio.chat.StudioChatRole
import com.venomai.free.buildstudio.chat.StudioConversation
import com.venomai.free.buildstudio.chat.StudioConversationRepository
import com.venomai.free.buildstudio.chat.StudioExecutionStep
import com.venomai.free.buildstudio.chat.StudioGeneratedArtifact
import com.venomai.free.buildstudio.chat.StudioTaskStatus
import com.venomai.free.buildstudio.chat.ZipArchiveInspector
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildStudioProviderClient
import com.venomai.free.buildstudio.providers.BuildStudioProviderVault
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.CustomAuthType
import com.venomai.free.buildstudio.providers.ProviderSlotConfig
import com.venomai.free.buildstudio.providers.TargetAiPipelineSettings
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

class BuildStudioWorkspaceUpgradeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun multiPagePdfBuilderAndValidator_generatesMultiplePagesAndRejectsCorrupt() {
        val longBody = (1..115).joinToString("\n") { "Section line #$it: Production architecture details and verification checks." }
        val result = PurePdfDocumentBuilder.buildMultiPagePdf("Venom Architecture Spec", longBody)
        assertTrue(result.pageCount >= 3)
        val (valid, err) = PurePdfDocumentBuilder.validatePdfBytes(result.bytes)
        assertTrue("Expected valid PDF, got: $err", valid)

        val (corruptValid, corruptErr) = PurePdfDocumentBuilder.validatePdfBytes("not a pdf".toByteArray())
        assertFalse(corruptValid)
        assertNotNull(corruptErr)
    }

    @Test
    fun zipArchiveInspector_validatesEntriesAndRejectsEmptyOrCorrupt() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("docs/ARCHITECTURE.md"))
            zos.write("# Architecture\nDetails".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("src/Main.kt"))
            zos.write("fun main() {}".toByteArray())
            zos.closeEntry()
        }
        val ok = ZipArchiveInspector.inspect(baos.toByteArray())
        assertTrue(ok.isValid)
        assertEquals(2, ok.entryCount)
        assertTrue(ok.entries.any { it.path == "docs/ARCHITECTURE.md" })

        val empty = ZipArchiveInspector.inspect(ByteArray(0))
        assertFalse(empty.isValid)
    }

    @Test
    fun conversationRepository_persistsUpdatesRenamesAndDeletesArtifacts() {
        val dir = tempFolder.newFolder("conv_repo")
        val repo = StudioConversationRepository(dir)
        val art = StudioGeneratedArtifact(
            id = "art-1",
            fileName = "guide.md",
            format = StudioArtifactFormat.MARKDOWN,
            bytes = "# Guide\nInitial body".toByteArray(),
            previewText = "# Guide"
        )
        repo.saveArtifact(art)
        val conv = StudioConversation(
            id = "conv-1",
            title = "Android Guide",
            messages = listOf(
                StudioChatMessage(
                    id = "m-1",
                    role = StudioChatRole.ASSISTANT,
                    text = "Done",
                    artifactIds = listOf(art.id)
                )
            )
        )
        repo.saveConversations(listOf(conv))

        val reloaded = StudioConversationRepository(dir).loadConversations()
        assertEquals(1, reloaded.size)
        assertEquals("Android Guide", reloaded[0].title)
        assertEquals(1, reloaded[0].messages[0].artifacts.size)

        val updated = repo.updateArtifactContent("art-1", "# Guide\nUpdated".toByteArray(), "# Guide\nUpdated", 1)
        assertNotNull(updated)
        assertTrue(String(updated!!.bytes).contains("Updated"))

        val renamed = repo.renameArtifact("art-1", "README.md")
        assertEquals("README.md", renamed?.fileName)
        assertTrue(repo.deleteArtifact("art-1"))
    }

    @Test
    fun taskEngine_tracksLifecycleAndBlocksDuplicateCompletedRetry() {
        val engine = BuildStudioTaskEngine(tempFolder.newFolder("task_engine"))
        val task = engine.enqueueTask("Generate Docs", "Create ARCHITECTURE.md", "Web")
        assertEquals(StudioTaskStatus.PLANNING, task.status)

        engine.updateStatus(task.id, StudioTaskStatus.PAUSED, "Paused")
        assertTrue(engine.canRetry(task.id))

        engine.updateStatus(task.id, StudioTaskStatus.COMPLETED, "Done")
        assertFalse(engine.canRetry(task.id))
        assertTrue(engine.clearFinishedTasks().isEmpty())
    }

    @Test
    fun chatEngine_injectsProjectContextAndEmitsRealExecutionSteps() {
        val server = ServerSocket(0)
        val port = server.localPort
        var capturedBody = ""
        val worker = thread(isDaemon = true) {
            server.accept().use { sock ->
                val input = sock.getInputStream()
                val headerBytes = ArrayList<Byte>()
                var prev4 = 0
                while (true) {
                    val b = input.read()
                    if (b == -1) break
                    headerBytes.add(b.toByte())
                    prev4 = (prev4 shl 8) or (b and 0xFF)
                    if (prev4 == 0x0D0A0D0A) break
                }
                val headerStr = String(headerBytes.toByteArray(), Charsets.UTF_8)
                val cl = Regex("Content-Length:\\s*(\\d+)", RegexOption.IGNORE_CASE)
                    .find(headerStr)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val bodyBuf = ByteArray(cl)
                var read = 0
                while (read < cl) {
                    val r = input.read(bodyBuf, read, cl - read)
                    if (r <= 0) break
                    read += r
                }
                capturedBody = String(bodyBuf, Charsets.UTF_8)

                val respJson = """
                    {
                      "choices": [{
                        "message": {
                          "content": "{\"plan\":[\"Inspect Portfolio\"],\"reply\":\"Created full markdown docs.\",\"tasks\":[\"Write ARCHITECTURE.md\"],\"files\":{\"ARCHITECTURE.md\":\"# Venom Architecture\\n\\n## Overview\\nFull production specification with modules and dependencies.\"}}"
                        }
                      }]
                    }
                """.trimIndent()
                val bytes = respJson.toByteArray(Charsets.UTF_8)
                sock.getOutputStream().write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray() + bytes
                )
                sock.getOutputStream().flush()
            }
        }

        val vault = object : BuildStudioProviderVault {
            override fun loadProviderApiKey(target: BuildTargetType, provider: BuildProviderType) = ""
            override fun saveProviderApiKey(target: BuildTargetType, provider: BuildProviderType, apiKey: String) {}
            override fun loadCustomHeaders(target: BuildTargetType, provider: BuildProviderType) = ""
            override fun saveCustomHeaders(target: BuildTargetType, provider: BuildProviderType, headersRaw: String) {}
            override fun allStoredSecrets(): List<String> = emptyList()
        }
        val engine = BuildStudioChatEngine(BuildStudioFallbackExecutor(BuildStudioProviderClient(), vault))
        val cfg = BuildStudioAiConfigStorage(
            websiteSettings = TargetAiPipelineSettings(
                target = BuildTargetType.WEBSITE,
                primaryProvider = BuildProviderType.CUSTOM,
                automaticFallbackEnabled = false
            ),
            websiteSlots = mapOf(
                BuildProviderType.CUSTOM to ProviderSlotConfig(
                    target = BuildTargetType.WEBSITE,
                    provider = BuildProviderType.CUSTOM,
                    baseUrl = "http://127.0.0.1:$port/v1",
                    customInferenceEndpoint = "http://127.0.0.1:$port/v1/chat/completions",
                    modelId = "senior-coder",
                    customAuthType = CustomAuthType.NONE
                )
            )
        )
        val project = BuildStudioProject(id = "p1", name = "Portfolio Pro", type = BuildProjectType.WEBSITE)
        val stages = mutableListOf<List<StudioExecutionStep>>()

        val msg = runBlocking {
            engine.sendStudioChat(
                config = cfg,
                target = BuildTargetType.WEBSITE,
                userPrompt = "Create architecture docs",
                activeProject = project,
                projectFiles = mapOf("index.html" to "<html><body>Portfolio</body></html>"),
                onStageUpdate = { stages.add(it) }
            )
        }
        worker.join(3000)
        server.close()

        assertTrue(capturedBody.contains("Portfolio Pro"))
        assertTrue(stages.isNotEmpty())
        assertTrue(msg.executionSteps.any { it.stage == "Verify Output" && it.completed })
        assertEquals("ARCHITECTURE.md", msg.artifacts.first().fileName)
        assertEquals(StudioArtifactFormat.MARKDOWN, msg.artifacts.first().format)
    }
}
