package com.venomai.free.buildstudio

import com.venomai.free.buildstudio.intelligence.BuildStudioVoiceCoordinator
import com.venomai.free.buildstudio.intelligence.BuildStudioVoiceIntent
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.storage.ProjectSaveResult
import com.venomai.free.buildstudio.web.LocalWebsiteServer
import com.venomai.free.buildstudio.web.WebsitePatchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class BuildStudioAutonomousVoiceAndLocalhostTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun localWebsiteServer_servesIndexHtmlOnFreeLoopbackPort_restartsAndStops() {
        val dir = tempFolder.newFolder("local_web")
        val html = "<!DOCTYPE html><html><head><style>body{color:black}</style></head><body><h1>Venom Localhost</h1><script>console.log(1)</script></body></html>"
        File(dir, "index.html").writeText(html, Charsets.UTF_8)

        val server = LocalWebsiteServer()
        val state1 = server.start(dir, "proj-1", "Portfolio")
        assertTrue(state1.isRunning)
        assertTrue(state1.port > 0)
        assertTrue(state1.url.startsWith("http://127.0.0.1:"))

        val conn = URL("${state1.url}/index.html").openConnection() as HttpURLConnection
        assertEquals(200, conn.responseCode)
        val body = conn.inputStream.bufferedReader().readText()
        assertTrue(body.contains("Venom Localhost"))
        conn.disconnect()

        val notFound = URL("${state1.url}/missing.js").openConnection() as HttpURLConnection
        assertEquals(404, notFound.responseCode)
        notFound.disconnect()

        val restarted = server.restart()
        assertTrue(restarted.isRunning)
        assertTrue(restarted.url.startsWith("http://127.0.0.1:"))

        val stopped = server.stop()
        assertFalse(stopped.isRunning)
    }

    @Test
    fun voiceCoordinator_detectsCreateEditInspectAndLocalhostConfirmations() {
        assertTrue(
            BuildStudioVoiceCoordinator.detectVoiceIntent("Venom ek portfolio website banao")
                is BuildStudioVoiceIntent.CreateWebsite
        )
        assertTrue(
            BuildStudioVoiceCoordinator.detectVoiceIntent(
                "Ismein contact form feature add karo",
                hasActiveWebsite = true
            ) is BuildStudioVoiceIntent.EditWebsite
        )
        assertTrue(
            BuildStudioVoiceCoordinator.detectVoiceIntent(
                "Yes, run it.",
                awaitingLocalhostConfirmation = true
            ) is BuildStudioVoiceIntent.ConfirmRunLocalhost
        )
        assertTrue(
            BuildStudioVoiceCoordinator.detectVoiceIntent(
                "Haan, run kar do.",
                awaitingLocalhostConfirmation = true
            ) is BuildStudioVoiceIntent.ConfirmRunLocalhost
        )
        assertTrue(
            BuildStudioVoiceCoordinator.detectVoiceIntent("Open website in Chrome.")
                is BuildStudioVoiceIntent.ConfirmRunLocalhost
        )
    }

    @Test
    fun singleFileWebsiteUpdate_persistsIsolatedMemoryAndRecoversAcrossReload() {
        val root = tempFolder.newFolder("repo_recover")
        val repo1 = BuildStudioProjectRepository(root)
        val initialHtml = "<!DOCTYPE html><html><head><style>body{margin:0}</style></head><body><header>Old</header><main>Keep</main><script>/*v1*/</script></body></html>"
        val saved = repo1.saveProject(
            name = "Voice Portfolio",
            type = BuildProjectType.WEBSITE,
            files = mapOf("index.html" to initialHtml),
            promptSummary = "Create portfolio"
        ) as ProjectSaveResult.Success

        // Incremental patch on same index.html without losing <main>Keep</main>
        val patch = WebsitePatchEngine.applyTargetedPatches(
            initialHtml,
            "<<<SEARCH\n<header>Old</header>\n===\n<header>New Updated Header</header>\n>>>"
        )
        assertTrue(patch.success)
        repo1.commitEditedVersion(
            projectId = saved.project.id,
            newFiles = mapOf("index.html" to patch.patchedHtml),
            label = "Voice Feature Add",
            promptSummary = "Update header",
            providerUsed = "Gemini",
            modelUsed = "2.5"
        )

        // Simulate app restart via fresh repository instance
        val repo2 = BuildStudioProjectRepository(root)
        val recovered = repo2.getProject(saved.project.id)!!
        val files = repo2.getProjectFiles(recovered.id)
        assertEquals(1, files.size)
        assertTrue(files["index.html"]!!.contains("<header>New Updated Header</header>"))
        assertTrue(files["index.html"]!!.contains("<main>Keep</main>"))
        assertEquals(2, recovered.currentVersionNumber)
    }
}
