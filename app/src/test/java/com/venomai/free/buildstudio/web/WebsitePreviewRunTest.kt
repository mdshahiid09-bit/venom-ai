package com.venomai.free.buildstudio.web

import com.venomai.free.brain.AIToolOrchestrator
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.io.path.createTempDirectory

class WebsitePreviewRunTest {

    @Test
    fun localWebsiteServer_servesActualIndexHtmlOnLoopback_andStopsCleanly() {
        val tempDir = createTempDirectory("venom_web_test").toFile()
        try {
            val html = "<!doctype html><html><body><h1>Venom Live Web Test</h1></body></html>"
            File(tempDir, "index.html").writeText(html, Charsets.UTF_8)

            val server = LocalWebsiteServer()
            val started = server.start(tempDir, "proj-1", "Test Site")
            assertTrue("Expected server running, got error=${started.errorMessage}", started.isRunning)
            assertTrue(started.url.startsWith("http://127.0.0.1:"))

            val conn = URL(started.url).openConnection() as HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            assertEquals(200, conn.responseCode)
            assertEquals("no-store", conn.getHeaderField("Cache-Control"))
            val body = conn.inputStream.bufferedReader().readText()
            assertTrue(body.contains("Venom Live Web Test"))
            conn.disconnect()

            val restarted = server.restart()
            assertTrue(restarted.isRunning)

            val stopped = server.stop()
            assertFalse(stopped.isRunning)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun localWebsiteServer_missingIndexHtml_reportsHonestError() {
        val tempDir = createTempDirectory("venom_web_empty").toFile()
        try {
            val server = LocalWebsiteServer()
            val state = server.start(tempDir, "proj-empty", "Empty")
            assertFalse(state.isRunning)
            assertNotNull(state.errorMessage)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun runWebsiteToolValidation_acceptsValidActions_rejectsInvalid() {
        listOf("start", "stop", "refresh", "open_chrome", "status").forEach { act ->
            assertNull(
                AIToolOrchestrator.validateToolArgs(
                    "run_website",
                    buildJsonObject { put("action", act) }
                )
            )
        }
        assertNotNull(
            AIToolOrchestrator.validateToolArgs(
                "run_website",
                buildJsonObject { put("action", "invalid_action") }
            )
        )
    }
}
