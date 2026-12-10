package com.venomai.free

import com.venomai.free.data.chat.GeminiChatClient
import com.venomai.free.data.model.TranscriptAttachmentRef
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatImageAttachmentPipelineTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun filterOutScreenTools_removesReadScreenAndKeepsOtherTools() {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("functionDeclarations", buildJsonArray {
                    add(buildJsonObject { put("name", "read_screen_tool") })
                    add(buildJsonObject { put("name", "screen_action_tool") })
                    add(buildJsonObject { put("name", "web_search_tool") })
                    add(buildJsonObject { put("name", "save_memory_tool") })
                })
            })
        }

        val filtered = GeminiChatClient.filterOutScreenTools(input)
        val decls = filtered.first().jsonObject["functionDeclarations"]!!.jsonArray
        val names = decls.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }

        assertFalse(names.contains("read_screen_tool"))
        assertFalse(names.contains("screen_action_tool"))
        assertTrue(names.contains("web_search_tool"))
        assertTrue(names.contains("save_memory_tool"))
    }

    @Test
    fun transcriptMessage_withImageAttachments_roundTripsAndSupportsLegacyJson() {
        val msg = TranscriptMessage(
            id = "m1",
            role = TranscriptRole.USER,
            text = "What is in this photo?",
            timestampMs = 1700000000000L,
            attachments = listOf(
                TranscriptAttachmentRef(
                    displayName = "29530.png",
                    mimeType = "image/jpeg",
                    localFilePath = "/data/user/0/com.venomai.free/files/chat_attachments/img_1.jpg",
                    isImage = true,
                    sizeBytes = 124500L
                )
            )
        )
        val encoded = json.encodeToString(msg)
        val decoded = json.decodeFromString<TranscriptMessage>(encoded)
        assertEquals(1, decoded.attachments.size)
        assertEquals("29530.png", decoded.attachments.first().displayName)
        assertTrue(decoded.attachments.first().isImage)

        val legacyJson = "{\"id\":\"old1\",\"role\":\"USER\",\"text\":\"Hello\",\"timestampMs\":1700000000000}"
        val legacyDecoded = json.decodeFromString<TranscriptMessage>(legacyJson)
        assertEquals("Hello", legacyDecoded.text)
        assertTrue(legacyDecoded.attachments.isEmpty())
    }
}
