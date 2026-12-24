package com.venomai.free.voice

import com.venomai.free.brain.AIToolOrchestrator
import com.venomai.free.data.live.GeminiLiveClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeIntegrationTest {

    @Test
    fun playYoutubeTimeout_exceedsSelectionAndPlaybackStages() {
        assertTrue(AIToolOrchestrator.YOUTUBE_TIMEOUT_MS > AIToolOrchestrator.TOOL_TIMEOUT_MS)
        assertTrue(AIToolOrchestrator.YOUTUBE_TIMEOUT_MS >= 25_000L)
    }

    @Test
    fun playYoutubeArgsValidation_requiresQueryForPlay_allowsPlaybackControlWithoutQuery() {
        val missingQueryPlay = AIToolOrchestrator.validateToolArgs(
            "play_youtube",
            buildJsonObject { put("action", "play") }
        )
        assertNotNull(missingQueryPlay)

        val validPlay = AIToolOrchestrator.validateToolArgs(
            "play_youtube",
            buildJsonObject {
                put("action", "play")
                put("query", "Arijit Singh Kesariya")
            }
        )
        assertNull(validPlay)

        listOf("pause", "resume", "next", "previous", "stop").forEach { act ->
            val err = AIToolOrchestrator.validateToolArgs(
                "play_youtube",
                buildJsonObject { put("action", act) }
            )
            assertNull("Expected $act without query to be valid, got: $err", err)
        }

        val invalidAction = AIToolOrchestrator.validateToolArgs(
            "play_youtube",
            buildJsonObject { put("action", "invalid_op") }
        )
        assertNotNull(invalidAction)
    }

    @Test
    fun toolDeclarations_preserveExact29ToolCount() {
        val declarations = GeminiLiveClient.buildAllToolsJsonArray()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
        assertEquals(103, declarations.size)
        assertTrue(declarations.any { it.jsonObject["name"]?.jsonPrimitive?.content == "play_youtube" })
    }
}
