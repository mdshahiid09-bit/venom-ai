package com.venomai.free.buildstudio

import com.venomai.free.buildstudio.chat.BuildStudioChatEngine
import com.venomai.free.buildstudio.chat.StudioArtifactFormat
import com.venomai.free.buildstudio.chat.WorkspaceFileAction
import com.venomai.free.buildstudio.chat.WorkspaceFileOperation
import com.venomai.free.buildstudio.chat.WorkspacePatchAndCommandEngine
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
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.storage.ProjectSaveResult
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

class BuildStudioPersistentWorkspaceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun zipImport_incrementalPatchOnMdAndJson_andUpdatedZipExport_preservesUntouchedFiles() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("ws_repo"))

        // 1. Create a ZIP containing README.md, config.json, and untouched.txt
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("README.md"))
            zos.write("# Old Title\nInitial line.".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("config.json"))
            zos.write("""{"version":1,"env":"dev"}""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("untouched.txt"))
            zos.write("DO_NOT_MODIFY_ME".toByteArray())
            zos.closeEntry()
        }

        val imported = repo.importZipArchiveAsProject("cloud-pack.zip", baos.toByteArray()) as ProjectSaveResult.Success
        val projectId = imported.project.id

        // 2. Apply incremental edits ONLY to README.md and config.json, plus create notes.md
        val mutation = WorkspacePatchAndCommandEngine.applyIncrementalOperations(
            projectId = projectId,
            operations = listOf(
                WorkspaceFileOperation(action = "patch", path = "README.md", search = "# Old Title", replace = "# Upgraded Title"),
                WorkspaceFileOperation(action = "edit", path = "config.json", content = """{"version":2,"env":"prod"}"""),
                WorkspaceFileOperation(action = "create", path = "docs/notes.md", content = "# Notes\nIncremental release notes.")
            ),
            repository = repo,
            providerUsed = "TestCoder",
            modelUsed = "coder-1",
            promptSummary = "Update title and config version"
        )
        assertTrue(mutation.success)
        assertEquals(3, mutation.fileChanges.size)

        val currentFiles = repo.getProjectFiles(projectId)
        assertTrue(currentFiles["README.md"]!!.contains("# Upgraded Title"))
        assertTrue(currentFiles["README.md"]!!.contains("Initial line."))
        assertEquals("DO_NOT_MODIFY_ME", currentFiles["untouched.txt"])
        assertEquals("""{"version":2,"env":"prod"}""", currentFiles["config.json"])

        // 3. Export updated ZIP and verify contents
        val exportedZip = repo.exportProjectAsVerifiedZip(projectId)
        assertNotNull(exportedZip)
        val insp = ZipArchiveInspector.inspect(exportedZip!!)
        assertTrue(insp.isValid)
        assertTrue(insp.entries.any { it.path == "docs/notes.md" })
        assertTrue(insp.entries.any { it.path == "untouched.txt" })
    }

    @Test
    fun invalidJsonEdit_triggersAutomaticCheckpointRollback() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("ws_rollback"))
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("settings.json"))
            zos.write("""{"valid":true}""".toByteArray())
            zos.closeEntry()
        }
        val imported = repo.importZipArchiveAsProject("json-app.zip", baos.toByteArray()) as ProjectSaveResult.Success
        val pid = imported.project.id

        val badMutation = WorkspacePatchAndCommandEngine.applyIncrementalOperations(
            projectId = pid,
            operations = listOf(
                WorkspaceFileOperation(action = "edit", path = "settings.json", content = "{ broken json !!!")
            ),
            repository = repo,
            providerUsed = "TestCoder",
            modelUsed = "coder-1",
            promptSummary = "Bad JSON"
        )
        assertFalse(badMutation.success)
        assertTrue(badMutation.rolledBack)
        assertEquals("""{"valid":true}""", repo.getProjectFiles(pid)["settings.json"])
    }

    @Test
    fun workspaceCommandExecution_runsRealShellAndBlocksUnsafeCommands() {
        val wsDir = tempFolder.newFolder("ws_cmd")
        val okRun = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(wsDir, "echo workspace-ok > check.txt && cat check.txt")
        assertEquals(0, okRun.exitCode)
        assertTrue(okRun.stdout.contains("workspace-ok"))

        val blocked = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(wsDir, "rm -rf /")
        assertEquals(-1, blocked.exitCode)
        assertTrue(blocked.stderr.contains("Blocked"))
    }

    @Test
    fun chatEngine_executesIncrementalWorkspaceOperationsAndExportsUpdatedZip() {
        val repo = BuildStudioProjectRepository(tempFolder.newFolder("ws_chat"))
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("README.md"))
            zos.write("# Starter\nOriginal".toByteArray())
            zos.closeEntry()
        }
        val imported = repo.importZipArchiveAsProject("starter-ws.zip", baos.toByteArray()) as ProjectSaveResult.Success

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
                    if (r <= 0) break
                    rem -= r
                }

                val respJson = """
                    {
                      "choices": [{
                        "message": {
                          "content": "{\"plan\":[\"Inspect README.md\"],\"reply\":\"Patched README.md and ran ls.\",\"tasks\":[\"Patch README.md\"],\"operations\":[{\"action\":\"patch\",\"path\":\"README.md\",\"search\":\"Original\",\"replace\":\"Updated Incrementally\"}],\"commands\":[\"ls -1\"],\"exportZip\":true}"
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
                    modelId = "coder",
                    customAuthType = CustomAuthType.NONE
                )
            )
        )

        val reply = runBlocking {
            engine.sendStudioChat(
                config = cfg,
                target = BuildTargetType.WEBSITE,
                userPrompt = "Update README.md incrementally and export zip",
                activeProject = imported.project,
                projectFiles = repo.getProjectFiles(imported.project.id),
                projectRepository = repo
            )
        }
        worker.join(3000)
        server.close()

        assertEquals(1, reply.fileChanges.size)
        assertEquals(WorkspaceFileAction.EDIT, reply.fileChanges[0].action)
        assertEquals(1, reply.commandRuns.size)
        assertEquals(0, reply.commandRuns[0].exitCode)
        assertTrue(reply.artifacts.any { it.format == StudioArtifactFormat.ZIP })
        assertTrue(repo.getProjectFiles(imported.project.id)["README.md"]!!.contains("Updated Incrementally"))
    }
}
