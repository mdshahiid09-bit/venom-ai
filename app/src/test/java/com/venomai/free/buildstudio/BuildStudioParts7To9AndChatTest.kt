package com.venomai.free.buildstudio

import com.venomai.free.brain.SystemPromptEngine
import com.venomai.free.buildstudio.backup.BackupSection
import com.venomai.free.buildstudio.backup.BuildStudioBackupManager
import com.venomai.free.buildstudio.chat.BuildStudioChatEngine
import com.venomai.free.buildstudio.chat.PurePdfDocumentBuilder
import com.venomai.free.buildstudio.chat.StudioArtifactFormat
import com.venomai.free.buildstudio.chat.StudioTaskStatus
import com.venomai.free.buildstudio.deploy.HostingProviderOption
import com.venomai.free.buildstudio.deploy.WebsiteDeploymentAssistant
import com.venomai.free.buildstudio.intelligence.BuildStudioProjectIntelligenceEngine
import com.venomai.free.buildstudio.intelligence.BuildStudioVoiceCoordinator
import com.venomai.free.buildstudio.intelligence.BuildStudioVoiceIntentType
import com.venomai.free.buildstudio.providers.BuildAiProviderConfig
import com.venomai.free.buildstudio.providers.BuildProviderPipelineConfig
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildStudioProviderClient
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.storage.ProjectSaveResult
import com.venomai.free.data.model.EntitlementState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.MemoryCategory
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanId
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.VenomSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.net.ServerSocket
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

class BuildStudioParts7To9AndChatTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun backupAndRestoreEntitlement_lockedOnFree_unlockedOnProAndMax() {
        val free = PlanEntitlementEngine.resolve(EntitlementState(planId = PlanId.FREE))
        assertFalse(free.buildStudioBackupRestoreAllowed)
        assertFalse(free.buildStudioWebsiteBuilderAllowed)
        assertFalse(free.buildStudioAndroidZipBuilderAllowed)

        val pro = PlanEntitlementEngine.resolve(
            EntitlementState(
                planId = PlanId.PRO,
                licenseStatus = EntitlementState.STATUS_ACTIVE,
                licenseValid = true
            )
        )
        assertTrue(pro.buildStudioBackupRestoreAllowed)
        assertTrue(pro.buildStudioWebsiteBuilderAllowed)
        assertTrue(pro.buildStudioAndroidZipBuilderAllowed)

        val max = PlanEntitlementEngine.resolve(
            EntitlementState(
                planId = PlanId.MAX,
                licenseStatus = EntitlementState.STATUS_ACTIVE,
                licenseValid = true
            )
        )
        assertTrue(max.buildStudioBackupRestoreAllowed)
    }

    @Test
    fun projectIntelligence_inspectsRealFilesAndDetectsIssuesAndVoiceIntent() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("projects_intel"))
        val saved = repo.saveNewProject(
            name = "Portfolio Pro",
            type = BuildProjectType.WEBSITE,
            files = mapOf(
                "index.html" to "<html><body><header><nav>Nav</nav></header><main><form></form></main></body></html>"
            ),
            summary = "Initial portfolio"
        ) as ProjectSaveResult.Success

        repo.updateProjectIntelligence(saved.project.id, "Personal portfolio showcase", listOf("Add dark mode"))
        val updated = repo.listProjects().first { it.id == saved.project.id }
        val matched = BuildStudioProjectIntelligenceEngine.findMatchingProject(
            "Meri portfolio website ka status batao",
            listOf(updated)
        )
        assertNotNull(matched)
        assertEquals(saved.project.id, matched?.id)

        val report = BuildStudioProjectIntelligenceEngine.inspectProject(
            updated,
            repo.getProjectFiles(saved.project.id)
        )
        assertTrue(report.implementedItems.any { it.contains("Header & Navigation") })
        assertTrue(report.implementedItems.any { it.contains("Interactive Form") })
        assertTrue(report.detectedIssues.any { it.contains("viewport", ignoreCase = true) })
        assertTrue(report.pendingItems.contains("Add dark mode"))

        val voiceIntent = BuildStudioVoiceCoordinator.detectVoiceIntent("Meri portfolio website ka status batao")
        assertEquals(BuildStudioVoiceIntentType.INSPECT_PROJECT_STATUS, voiceIntent.type)
    }

    @Test
    fun deploymentAssistant_generatesTermuxFirebaseGuideAndVerifiesLiveUrl() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("projects_deploy"))
        val saved = repo.saveNewProject(
            name = "Landing Page",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to "<html><body><h1>Hello</h1></body></html>"),
            summary = "v1"
        ) as ProjectSaveResult.Success

        val guide = WebsiteDeploymentAssistant.generateGuide(
            provider = HostingProviderOption.FIREBASE_HOSTING,
            project = saved.project,
            files = repo.getProjectFiles(saved.project.id)
        )
        assertTrue(guide.termuxFirebaseSteps.any { it.contains("pkg install nodejs-lts", ignoreCase = true) })
        assertTrue(guide.termuxFirebaseSteps.any { it.contains("firebase init hosting", ignoreCase = true) })
        assertTrue(guide.termuxFirebaseSteps.any { it.contains("firebase deploy", ignoreCase = true) })
        assertTrue(guide.quotaInfo.freeTierLimits.contains("Spark Free Plan"))

        // Local HTTP server to test real HTTP 200 vs 404 verification
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(isDaemon = true) {
            repeat(2) {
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
                    val reqLine = String(headerBytes.toByteArray(), Charsets.UTF_8).lineSequence().firstOrNull().orEmpty()
                    val statusLine = if (reqLine.contains("/live")) "HTTP/1.1 200 OK" else "HTTP/1.1 404 Not Found"
                    val body = "ok".toByteArray(Charsets.UTF_8)
                    val response = "$statusLine\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.UTF_8) + body
                    sock.getOutputStream().write(response)
                    sock.getOutputStream().flush()
                }
            }
        }

        val okResult = runBlocking { WebsiteDeploymentAssistant.verifyLiveUrl("http://127.0.0.1:$port/live") }
        val failResult = runBlocking { WebsiteDeploymentAssistant.verifyLiveUrl("http://127.0.0.1:$port/missing") }
        worker.join(3000)
        server.close()

        assertTrue(okResult.isLive)
        assertEquals(200, okResult.httpCode)
        assertFalse(failResult.isLive)
        assertEquals(404, failResult.httpCode)
    }

    @Test
    fun backupManager_encryptsExcludesApiKeys_rejectsWrongPasswordAndTamper() {
        val backupDir = tempFolder.newFolder("backups")
        val projDir = tempFolder.newFolder("projects_backup")
        val backupMgr = BuildStudioBackupManager(backupDir)
        val repo = BuildStudioProjectRepository(projDir)
        repo.saveNewProject(
            name = "Backup Test Site",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to "<html><body>Safe</body></html>"),
            summary = "v1"
        )

        val secretKey = "SUPER-SECRET-API-KEY-DO-NOT-EXPORT"
        val aiConfig = BuildStudioAiConfigStorage(
            websitePipeline = BuildProviderPipelineConfig(
                selectedProvider = BuildProviderType.OPENROUTER,
                providers = listOf(
                    BuildAiProviderConfig(
                        type = BuildProviderType.OPENROUTER,
                        apiKey = secretKey,
                        selectedModelId = "openrouter/auto"
                    )
                )
            )
        )

        val createResult = backupMgr.createEncryptedBackup(
            password = "StrongPass#2026",
            sections = BackupSection.entries.toSet(),
            appVersionName = "1.0.88",
            settings = VenomSettings(voiceName = "Fenrir"),
            customInstructions = GlobalCustomInstructionsConfig(enabled = true, instructions = listOf("Be concise")),
            girlfriendMode = GirlfriendModeConfig.defaultConfig().copy(name = "Aria"),
            memories = listOf(MemoryEntry(category = MemoryCategory.PERSONAL, content = "Likes Kotlin")),
            transcripts = listOf(TranscriptMessage(role = "user", text = "Hello")),
            aiConfig = aiConfig,
            projectRepository = repo
        )
        assertTrue(createResult.success)
        val bytes = createResult.archiveBytes!!

        // Verify raw ZIP contains manifest.json + payload.enc and NEVER leaks raw secretKey
        val rawZipAsText = String(bytes, Charsets.UTF_8)
        assertFalse(rawZipAsText.contains(secretKey))

        val wrongPw = backupMgr.inspectAndDecryptBackup(bytes, "WrongPass")
        assertFalse(wrongPw.valid)

        val validPreview = backupMgr.inspectAndDecryptBackup(bytes, "StrongPass#2026")
        assertTrue(validPreview.valid)
        assertEquals(1, validPreview.payload?.memories?.size)
        assertEquals(1, validPreview.payload?.websiteProjects?.size)
        // Decrypted AI config also strips API keys
        val restoredKey = validPreview.payload?.aiProvidersConfig?.websitePipeline?.providers?.firstOrNull()?.apiKey.orEmpty()
        assertEquals("", restoredKey)

        // Tamper payload check
        val tampered = bytes.copyOf()
        tampered[tampered.size - 15] = (tampered[tampered.size - 15].toInt() xor 0x55).toByte()
        val tamperedPreview = backupMgr.inspectAndDecryptBackup(tampered, "StrongPass#2026")
        assertFalse(tamperedPreview.valid)
    }

    @Test
    fun studioChatEngine_buildsPdfZipMdTxtFromCodingProvider() {
        val pdfBytes = PurePdfDocumentBuilder.buildPdf("Venom Build Spec", "Line 1\nLine 2")
        val pdfHeader = String(pdfBytes.copyOfRange(0, 8), Charsets.US_ASCII)
        assertTrue(pdfHeader.startsWith("%PDF-1.4"))

        val server = ServerSocket(0)
        val port = server.localPort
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
                var rem = cl
                val buf = ByteArray(1024)
                while (rem > 0) {
                    val r = input.read(buf, 0, minOf(rem, buf.size))
                    if (r == -1) break
                    rem -= r
                }

                val jsonPayload = """
                    {
                      "choices": [{
                        "message": {
                          "content": "{\"reply\":\"Generated all requested files.\",\"tasks\":[\"Plan architecture\",\"Export files\"],\"files\":{\"spec.pdf\":\"Venom PDF Spec Body\",\"notes.md\":\"# Notes\",\"todo.txt\":\"Task 1\"},\"packageAsZip\":true,\"zipName\":\"bundle.zip\"}"
                        }
                      }]
                    }
                """.trimIndent()
                val body = jsonPayload.toByteArray(Charsets.UTF_8)
                val response = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.UTF_8) + body
                sock.getOutputStream().write(response)
                sock.getOutputStream().flush()
            }
        }

        val providerClient = BuildStudioProviderClient()
        val chatEngine = BuildStudioChatEngine(BuildStudioFallbackExecutor(providerClient))
        val cfg = BuildStudioAiConfigStorage(
            websitePipeline = BuildProviderPipelineConfig(
                selectedProvider = BuildProviderType.CUSTOM,
                providers = listOf(
                    BuildAiProviderConfig(
                        type = BuildProviderType.CUSTOM,
                        baseUrl = "http://127.0.0.1:$port/v1/chat/completions",
                        selectedModelId = "local-coder"
                    )
                )
            )
        )

        val msg = runBlocking {
            chatEngine.sendStudioChat(
                config = cfg,
                target = BuildTargetType.WEBSITE,
                userPrompt = "Build spec.pdf, notes.md, todo.txt and bundle.zip"
            )
        }
        worker.join(3000)
        server.close()

        assertTrue(msg.tasks.any { it.status == StudioTaskStatus.COMPLETED })
        assertTrue(msg.artifacts.any { it.format == StudioArtifactFormat.PDF && String(it.bytes, Charsets.US_ASCII).startsWith("%PDF-1.4") })
        assertTrue(msg.artifacts.any { it.format == StudioArtifactFormat.MARKDOWN && it.fileName == "notes.md" })
        assertTrue(msg.artifacts.any { it.format == StudioArtifactFormat.TXT && it.fileName == "todo.txt" })
        val zipArt = msg.artifacts.firstOrNull { it.format == StudioArtifactFormat.ZIP }
        assertNotNull(zipArt)
        val zipEntries = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipArt!!.bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                zipEntries.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertTrue(zipEntries.contains("notes.md"))
        assertTrue(zipEntries.contains("todo.txt"))
    }

    @Test
    fun systemPromptEngine_includesPlanEntitlementsMatrix() {
        val prompt = SystemPromptEngine.build(
            settings = VenomSettings(),
            memories = emptyList(),
            customInstructions = GlobalCustomInstructionsConfig(),
            girlfriendMode = GirlfriendModeConfig.defaultConfig()
        )
        assertTrue(prompt.contains("[6D. PLAN ENTITLEMENTS MATRIX & BUILD STUDIO CAPABILITIES]"))
        assertTrue(prompt.contains("FREE PLAN"))
        assertTrue(prompt.contains("PRO PLAN"))
        assertTrue(prompt.contains("MAX PLAN"))
        assertTrue(prompt.contains("Backup & Restore Center"))
    }
}
