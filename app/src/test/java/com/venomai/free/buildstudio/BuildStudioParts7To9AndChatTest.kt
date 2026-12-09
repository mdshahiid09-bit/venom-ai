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
import com.venomai.free.buildstudio.intelligence.BuildStudioVoiceIntent
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildStudioProviderClient
import com.venomai.free.buildstudio.providers.BuildStudioProviderVault
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.CustomAuthType
import com.venomai.free.buildstudio.providers.ProviderSlotConfig
import com.venomai.free.buildstudio.providers.TargetAiPipelineSettings
import com.venomai.free.buildstudio.storage.BuildProjectIntelligence
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.storage.ProjectSaveResult
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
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
        val free = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE)
        )
        assertFalse(free.buildStudioBackupRestoreAllowed)
        assertFalse(free.buildStudioWebsiteBuilderAllowed)
        assertFalse(free.buildStudioAndroidZipBuilderAllowed)

        val pro = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE)
        )
        assertTrue(pro.buildStudioBackupRestoreAllowed)
        assertTrue(pro.buildStudioWebsiteBuilderAllowed)
        assertTrue(pro.buildStudioAndroidZipBuilderAllowed)

        val max = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.ACTIVE)
        )
        assertTrue(max.buildStudioBackupRestoreAllowed)
    }

    @Test
    fun projectIntelligence_inspectsRealFilesAndDetectsIssuesAndVoiceIntent() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("projects_intel"))
        val saved = repo.saveProject(
            name = "Portfolio Pro",
            type = BuildProjectType.WEBSITE,
            files = mapOf(
                "index.html" to "<html><body><header><nav>Nav</nav></header><main><form></form></main></body></html>"
            ),
            promptSummary = "Initial portfolio"
        ) as ProjectSaveResult.Success

        repo.updateProjectIntelligence(
            saved.project.id,
            BuildProjectIntelligence(
                purpose = "Personal portfolio showcase",
                pendingFeatures = listOf("Add dark mode")
            )
        )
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
        assertTrue(voiceIntent is BuildStudioVoiceIntent.InspectProject)
    }

    @Test
    fun deploymentAssistant_generatesTermuxFirebaseGuideAndVerifiesLiveUrl() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("projects_deploy"))
        val saved = repo.saveProject(
            name = "Landing Page",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to "<html><body><h1>Hello</h1></body></html>"),
            promptSummary = "v1"
        ) as ProjectSaveResult.Success

        val guide = WebsiteDeploymentAssistant.generateGuide(
            provider = HostingProviderOption.FIREBASE_HOSTING,
            project = saved.project,
            files = repo.getProjectFiles(saved.project.id)
        )
        assertTrue(guide.termuxFirebaseSteps.any { it.contains("pkg install -y nodejs-lts", ignoreCase = true) })
        assertTrue(guide.termuxFirebaseSteps.any { it.contains("firebase init hosting", ignoreCase = true) })
        assertTrue(guide.termuxFirebaseSteps.any { it.contains("firebase deploy", ignoreCase = true) })
        assertTrue(guide.quotaInfo.freeTierLimits.contains("Spark Free Plan"))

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
        repo.saveProject(
            name = "Backup Test Site",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to "<html><body>Safe</body></html>"),
            promptSummary = "v1"
        )

        val secretKey = "SUPER-SECRET-API-KEY-DO-NOT-EXPORT"
        val aiConfig = BuildStudioAiConfigStorage(
            websiteSettings = TargetAiPipelineSettings(
                target = BuildTargetType.WEBSITE,
                primaryProvider = BuildProviderType.OPENROUTER
            ),
            websiteSlots = mapOf(
                BuildProviderType.OPENROUTER to ProviderSlotConfig(
                    target = BuildTargetType.WEBSITE,
                    provider = BuildProviderType.OPENROUTER,
                    modelId = "openrouter/auto"
                )
            )
        )

        val createResult = backupMgr.createEncryptedBackup(
            password = "StrongPass#2026",
            sections = BackupSection.entries.toSet(),
            appVersionName = "1.0.88",
            settings = VenomSettings(voiceName = "Fenrir", apiKey = secretKey),
            customInstructions = GlobalCustomInstructionsConfig(text = "Be concise", enabled = true),
            girlfriendMode = GirlfriendModeConfig.defaultConfig(),
            memories = listOf(MemoryEntry(id = "mem-1", text = "Likes Kotlin", category = "Personal")),
            transcripts = listOf(TranscriptMessage(id = "msg-1", role = TranscriptRole.USER, text = "Hello", timestampMs = 1000L)),
            aiConfig = aiConfig,
            projectRepository = repo
        )
        assertTrue(createResult.success)
        val bytes = createResult.archiveBytes

        // Verify raw ZIP contains encrypted payload and NEVER leaks raw secretKey
        val rawZipAsText = String(bytes, Charsets.UTF_8)
        assertFalse(rawZipAsText.contains(secretKey))

        val wrongPw = backupMgr.inspectAndDecryptBackup(bytes, "WrongPass")
        assertFalse(wrongPw.isValid)

        val validPreview = backupMgr.inspectAndDecryptBackup(bytes, "StrongPass#2026")
        assertTrue(validPreview.isValid)
        assertEquals(1, validPreview.payload?.memories?.size)
        assertEquals(1, validPreview.payload?.websiteProjects?.size)

        // Tamper payload.enc entry inside the ZIP and verify AES-GCM / SHA-256 tamper detection fails
        val tamperedBaos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(tamperedBaos).use { zos ->
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val data = zis.readBytes()
                    if (entry.name == "payload.enc" && data.size > 10) {
                        data[data.size / 2] = (data[data.size / 2].toInt() xor 0x55).toByte()
                    }
                    zos.putNextEntry(java.util.zip.ZipEntry(entry.name))
                    zos.write(data)
                    zos.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        val tamperedPreview = backupMgr.inspectAndDecryptBackup(tamperedBaos.toByteArray(), "StrongPass#2026")
        assertFalse(tamperedPreview.isValid)
    }

    @Test
    fun studioChatEngine_buildsPdfZipMdTxtFromCodingProvider() {
        val pdfBytes = PurePdfDocumentBuilder.buildSimpleTextPdf("Venom Build Spec", "Line 1\nLine 2")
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

        val vault = object : BuildStudioProviderVault {
            override fun loadProviderApiKey(target: BuildTargetType, provider: BuildProviderType) = ""
            override fun saveProviderApiKey(target: BuildTargetType, provider: BuildProviderType, apiKey: String) {}
            override fun loadCustomHeaders(target: BuildTargetType, provider: BuildProviderType) = ""
            override fun saveCustomHeaders(target: BuildTargetType, provider: BuildProviderType, headersRaw: String) {}
            override fun allStoredSecrets(): List<String> = emptyList()
        }
        val providerClient = BuildStudioProviderClient()
        val chatEngine = BuildStudioChatEngine(BuildStudioFallbackExecutor(providerClient, vault))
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
                    modelId = "local-coder",
                    customAuthType = CustomAuthType.NONE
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
        val prompt = SystemPromptEngine().assemble(
            settings = VenomSettings(),
            memories = emptyList(),
            recentContext = emptyList()
        )
        assertTrue(prompt.contains("[6D. PLAN ENTITLEMENTS MATRIX & BUILD STUDIO CAPABILITIES]"))
        assertTrue(prompt.contains("FREE"))
        assertTrue(prompt.contains("PRO"))
        assertTrue(prompt.contains("MAX"))
        assertTrue(prompt.contains("Encrypted Backup & Restore"))
    }
}
