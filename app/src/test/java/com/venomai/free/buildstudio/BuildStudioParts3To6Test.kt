package com.venomai.free.buildstudio

import com.venomai.free.buildstudio.androidbuilder.AndroidBuildStage
import com.venomai.free.buildstudio.androidbuilder.AndroidZipGenerator
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildStudioProviderClient
import com.venomai.free.buildstudio.providers.BuildStudioProviderVault
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.ProviderSlotConfig
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.storage.BuildVerificationStatus
import com.venomai.free.buildstudio.storage.ProjectSaveResult
import com.venomai.free.buildstudio.web.DiffLineType
import com.venomai.free.buildstudio.web.WebsiteBuildStage
import com.venomai.free.buildstudio.web.WebsiteGeneratorEngine
import com.venomai.free.buildstudio.web.WebsitePatchEngine
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

class BuildStudioParts3To6Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryVault : BuildStudioProviderVault {
        private val keys = mutableMapOf<Pair<BuildTargetType, BuildProviderType>, String>()
        override fun loadProviderApiKey(target: BuildTargetType, provider: BuildProviderType): String =
            keys[target to provider].orEmpty()
        override fun saveProviderApiKey(target: BuildTargetType, provider: BuildProviderType, apiKey: String) {
            keys[target to provider] = apiKey.trim()
        }
        override fun loadCustomHeaders(target: BuildTargetType, provider: BuildProviderType): String = ""
        override fun saveCustomHeaders(target: BuildTargetType, provider: BuildProviderType, headersRaw: String) = Unit
        override fun allStoredSecrets(): List<String> = keys.values.toList()
    }

    private class MiniHttpServer(
        private val handler: (String) -> Pair<Int, String>
    ) : AutoCloseable {
        private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val port: Int get() = socket.localPort

        private val worker = thread(isDaemon = true) {
            while (running.get()) {
                val client = try { socket.accept() } catch (_: Exception) { break }
                try {
                    client.use { s ->
                        val input = s.getInputStream()
                        // Read HTTP headers byte-by-byte until CRLF CRLF so Content-Length (bytes) stays exact
                        val headerBuf = ByteArrayOutputStream()
                        var prev4 = 0
                        while (true) {
                            val b = input.read()
                            if (b == -1) break
                            headerBuf.write(b)
                            prev4 = ((prev4 shl 8) or (b and 0xFF))
                            if (prev4 == 0x0D0A0D0A) break
                        }
                        val headerLines = headerBuf.toString(Charsets.UTF_8.name()).split("\r\n")
                        val reqLine = headerLines.firstOrNull().orEmpty()
                        if (reqLine.isBlank()) return@use
                        val path = reqLine.split(" ").getOrElse(1) { "/" }
                        val contentLen = headerLines
                            .firstOrNull { it.lowercase().startsWith("content-length:") }
                            ?.substringAfter(':')
                            ?.trim()
                            ?.toIntOrNull() ?: 0
                        var remaining = contentLen
                        val discard = ByteArray(1024)
                        while (remaining > 0) {
                            val n = input.read(discard, 0, minOf(discard.size, remaining))
                            if (n <= 0) break
                            remaining -= n
                        }
                        val (code, body) = handler(path)
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val hdr = "HTTP/1.1 $code OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        s.getOutputStream().apply {
                            write(hdr.toByteArray(Charsets.UTF_8))
                            write(bytes)
                            flush()
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        override fun close() {
            running.set(false)
            try { socket.close() } catch (_: Exception) {}
            worker.join(1000)
        }
    }

    @Test
    fun repositorySupportsCrudOverwriteProtectionFavoritesFoldersTagsAndStorageUsage() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("bs_repo"))
        val first = repo.saveProject(
            name = "Portfolio",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to "<html><body><h1>Hello</h1></body></html>"),
            folder = "Work",
            tags = listOf("landing", "portfolio")
        )
        assertTrue(first is ProjectSaveResult.Success)
        val p1 = (first as ProjectSaveResult.Success).project

        // Overwrite protection rejects duplicate name when allowOverwrite == false
        val conflict = repo.saveProject(
            name = "portfolio",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to "<html><body><h1>New</h1></body></html>"),
            allowOverwrite = false
        )
        assertTrue(conflict is ProjectSaveResult.NameConflict)

        // Duplicate, favorite, folder/tags, rename, delete
        val dup = repo.duplicateProject(p1.id)
        assertNotNull(dup)
        assertEquals("Portfolio Copy", dup!!.name)

        val fav = repo.toggleFavorite(dup.id)
        assertTrue(fav!!.isFavorite)

        repo.updateFolderAndTags(dup.id, "Personal", listOf("demo", "v2"))
        val updatedDup = repo.getProject(dup.id)!!
        assertEquals("Personal", updatedDup.folder)
        assertEquals(listOf("demo", "v2"), updatedDup.tags)

        val usage = repo.calculateStorageUsage()
        assertEquals(2, usage.projectCount)
        assertEquals(2, usage.websiteCount)
        assertTrue(usage.totalBytesUsed > 0L)

        assertTrue(repo.deleteProject(dup.id))
        assertEquals(1, repo.listProjects().size)
    }

    @Test
    fun websiteGeneratorProducesValidatedSingleFileHtmlWithStagesAndRejectsReactOutput() = runBlocking {
        val validHtml = """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Orbit</title><style>body{margin:0}</style></head>
            <body><!-- BACKEND_NOTICE: Contact form requires a real backend API. --><header><nav>Orbit</nav></header><main><section><h1 id="hero">Orbit</h1><form><button>Send</button></form></section></main><script>console.log('ready')</script></body>
            </html>
        """.trimIndent()

        MiniHttpServer {
            val escaped = validHtml.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            200 to """{"candidates":[{"content":{"parts":[{"text":"```html\n$escaped\n```"}]}}]}"""
        }.use { server ->
            val vault = InMemoryVault().apply {
                saveProviderApiKey(BuildTargetType.WEBSITE, BuildProviderType.GEMINI, "gem-web-123456")
            }
            val cfg = BuildStudioAiConfigStorage().withUpdatedSlot(
                ProviderSlotConfig.defaultFor(BuildTargetType.WEBSITE, BuildProviderType.GEMINI)
                    .copy(baseUrl = "http://127.0.0.1:${server.port}/v1beta", modelId = "gemini-2.5-flash")
            )
            val engine = WebsiteGeneratorEngine(BuildStudioFallbackExecutor(BuildStudioProviderClient(), vault, 0L))
            val stages = mutableListOf<WebsiteBuildStage>()
            val outcome = engine.generateWebsite(
                config = cfg,
                masterPrompt = "Build Orbit portfolio with contact form",
                onStageChanged = { st, _ -> stages.add(st) }
            )
            assertTrue(outcome.success)
            assertTrue(outcome.html.contains("<!DOCTYPE html>"))
            assertTrue("Header & Navigation" in outcome.detectedSections)
            assertNotNull(outcome.backendNotice)
            assertEquals(WebsiteBuildStage.COMPLETED, stages.last())

            // Reject React/Next.js output
            val rejected = engine.validateAndExtractSingleFileHtml("<html><body>import React from 'react';</body></html>")
            assertFalse(rejected.isValid)
        }
    }

    @Test
    fun websitePatchEngineSupportsTargetedEditsDiffViewerAutoBackupRollbackAndUndoRedo() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("bs_patch"))
        val v1Html = """
            <!DOCTYPE html>
            <html><body>
            <header><h1 id="hero">Old Title</h1></header>
            <section><p>Keep this intact</p></section>
            </body></html>
        """.trimIndent()

        val saved = (repo.saveProject(
            name = "PatchSite",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to v1Html)
        ) as ProjectSaveResult.Success).project

        val elements = WebsitePatchEngine.extractEditableElements(v1Html)
        assertTrue(elements.any { it.idAttr == "hero" })

        val backup = repo.createAutoBackupBeforeEdit(saved.id)
        assertNotNull(backup)
        assertTrue(backup!!.isAutoBackup)

        val patchResp = """
            <<<SEARCH
            <header><h1 id="hero">Old Title</h1></header>
            ===
            <header><h1 id="hero">New Hero Title</h1></header>
            >>>
        """.trimIndent()
        val patch = WebsitePatchEngine.applyTargetedPatches(v1Html, patchResp)
        assertTrue(patch.success)
        assertTrue(patch.patchedHtml.contains("New Hero Title"))
        assertTrue(patch.patchedHtml.contains("Keep this intact"))
        assertTrue(patch.diffLines.any { it.type == DiffLineType.ADDED })
        assertTrue(patch.diffLines.any { it.type == DiffLineType.REMOVED })

        repo.commitEditedVersion(saved.id, mapOf("index.html" to patch.patchedHtml), "AI Patch", "Update hero", "Gemini", "2.5")
        assertTrue(repo.getPrimaryHtml(saved.id)!!.contains("New Hero Title"))

        // Bad patch fails safely without breaking original HTML
        val badPatch = WebsitePatchEngine.applyTargetedPatches(patch.patchedHtml, "<<<SEARCH\nNON_EXISTENT\n===\nX\n>>>")
        assertFalse(badPatch.success)

        // Undo -> Redo -> Restore
        val undone = repo.undoVersion(saved.id)
        assertNotNull(undone)
        assertTrue(repo.getPrimaryHtml(saved.id)!!.contains("Old Title"))

        val redone = repo.redoVersion(saved.id)
        assertNotNull(redone)
        assertTrue(repo.getPrimaryHtml(saved.id)!!.contains("New Hero Title"))

        repo.restoreVersion(saved.id, 1)
        assertTrue(repo.getPrimaryHtml(saved.id)!!.contains("Old Title"))
    }

    @Test
    fun androidZipGeneratorPackagesVerifiedWrapperJarAndMarksOutputUnverified() = runBlocking {
        // Create valid incompressible binary jar (> 10 KB) mimicking official gradle-wrapper.jar asset
        val jarBaos = ByteArrayOutputStream()
        ZipOutputStream(jarBaos).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            val randomBytes = ByteArray(14_000)
            java.util.Random(42).nextBytes(randomBytes)
            zos.write(randomBytes)
            zos.closeEntry()
        }
        val fakeOfficialWrapperJar = jarBaos.toByteArray()

        val aiJson = buildJsonObject {
            put("appName", "Task Pulse")
            put("packageName", "com.example.taskpulse")
            put("summary", "Compose task tracker")
            put("files", buildJsonObject {
                put("app/src/main/java/com/example/taskpulse/MainActivity.kt", "package com.example.taskpulse\nclass MainActivity")
            })
        }.toString()

        MiniHttpServer {
            val geminiPayload = buildJsonObject {
                put("candidates", buildJsonArray {
                    add(buildJsonObject {
                        put("content", buildJsonObject {
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", aiJson) })
                            })
                        })
                    })
                })
            }.toString()
            200 to geminiPayload
        }.use { server ->
            val vault = InMemoryVault().apply {
                saveProviderApiKey(BuildTargetType.ANDROID, BuildProviderType.GEMINI, "gem-and-123456")
            }
            val cfg = BuildStudioAiConfigStorage().withUpdatedSlot(
                ProviderSlotConfig.defaultFor(BuildTargetType.ANDROID, BuildProviderType.GEMINI)
                    .copy(baseUrl = "http://127.0.0.1:${server.port}/v1beta", modelId = "gemini-2.5-flash")
            )

            val generator = AndroidZipGenerator(BuildStudioFallbackExecutor(BuildStudioProviderClient(), vault, 0L))
            val stages = mutableListOf<AndroidBuildStage>()
            val outcome = generator.generateAndroidZip(
                context = null,
                config = cfg,
                masterPrompt = "Build a Compose task tracker app",
                wrapperJarOverride = fakeOfficialWrapperJar,
                onStageChanged = { stages.add(it) }
            )

            assertTrue(outcome.errorMessage ?: "generation failed", outcome.success)
            assertEquals("com.example.taskpulse", outcome.packageName)
            assertEquals(BuildVerificationStatus.UNVERIFIED, outcome.verificationStatus)
            assertNotNull(outcome.integrity)
            assertTrue(outcome.integrity!!.errorMessage ?: "integrity invalid", outcome.integrity!!.isValid)
            assertTrue("missing wrapper jar", outcome.integrity!!.hasWrapperJar)
            assertTrue("missing build.gradle.kts", outcome.integrity!!.hasBuildGradle)
            assertTrue("missing AndroidManifest.xml", outcome.integrity!!.hasManifest)
            assertTrue("missing AGENTS.md", outcome.integrity!!.hasAgentsMd)
            assertEquals(AndroidBuildStage.COMPLETED, stages.last())
        }
    }
}
