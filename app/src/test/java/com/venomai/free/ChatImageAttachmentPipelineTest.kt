package com.venomai.free

import com.venomai.free.data.chat.ChatAttachment
import com.venomai.free.data.chat.ChatVisionClient
import com.venomai.free.data.chat.ChatVisionConfig
import com.venomai.free.data.chat.ChatVisionProviderType
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertNotNull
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
    fun buildInitialContents_enforcesStrictAlternationAndPlacesInlineDataFirst() {
        val client = GeminiChatClient()
        val messyHistory = listOf(
            "Assistant: Stray leading assistant turn",
            "User: Hello",
            "User: Second consecutive user line",
            "Assistant: Hi there",
            "User: [Attached: 29530.png]"
        )
        val img = ChatAttachment(
            displayName = "29530.png",
            mimeType = "image/jpeg",
            base64Data = "/9j/4AAQSkZJRg==",
            isImage = true,
            sizeBytes = 1024L
        )
        val contents = client.buildInitialContents(
            recentContext = messyHistory,
            userText = "Is image me kya hai?",
            attachments = listOf(img)
        )

        // Must start with user and strictly alternate user -> model -> user
        assertEquals(3, contents.size)
        assertEquals("user", contents[0]["role"]?.jsonPrimitive?.contentOrNull)
        assertEquals("model", contents[1]["role"]?.jsonPrimitive?.contentOrNull)
        assertEquals("user", contents[2]["role"]?.jsonPrimitive?.contentOrNull)

        // Final turn must contain inlineData first, then text
        val finalParts = contents[2]["parts"]!!.jsonArray
        assertNotNull(finalParts[0].jsonObject["inlineData"])
        assertTrue(finalParts[1].jsonObject["text"]!!.jsonPrimitive.content.contains("Is image me kya hai?"))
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

    @Test
    fun chatVisionClient_buildsValidGroqOpenAiMultimodalPayload() {
        val client = ChatVisionClient()
        val img = ChatAttachment(
            displayName = "photo.jpg",
            mimeType = "image/jpeg",
            base64Data = "/9j/4AAQSkZJRg==",
            isImage = true,
            sizeBytes = 512L
        )
        val payloadStr = client.buildOpenAiVisionPayload(
            model = ChatVisionProviderType.GROQ.defaultModel,
            userText = "Is photo me kya hai?",
            attachments = listOf(img),
            recentContext = listOf("User: Hi", "Assistant: Hello"),
            systemInstruction = ""
        )
        val obj = json.parseToJsonElement(payloadStr).jsonObject
        assertEquals(ChatVisionProviderType.GROQ.defaultModel, obj["model"]?.jsonPrimitive?.contentOrNull)
        val msgs = obj["messages"]!!.jsonArray
        val lastMsg = msgs.last().jsonObject
        assertEquals("user", lastMsg["role"]?.jsonPrimitive?.contentOrNull)
        val parts = lastMsg["content"]!!.jsonArray
        assertEquals("text", parts[0].jsonObject["type"]?.jsonPrimitive?.contentOrNull)
        assertEquals("image_url", parts[1].jsonObject["type"]?.jsonPrimitive?.contentOrNull)
        val url = parts[1].jsonObject["image_url"]!!.jsonObject["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        assertTrue(url.startsWith("data:image/jpeg;base64,"))
    }

    @Test
    fun chatVisionClient_requiresDedicatedKeyWithoutFallingBackToGemini() = runBlocking {
        val client = ChatVisionClient()
        val cfg = ChatVisionConfig(
            provider = ChatVisionProviderType.GROQ,
            modelId = ChatVisionProviderType.GROQ.defaultModel,
            apiKey = ""
        )
        val img = ChatAttachment(
            displayName = "photo.jpg",
            mimeType = "image/jpeg",
            base64Data = "/9j/4AAQSkZJRg==",
            isImage = true,
            sizeBytes = 512L
        )
        val res = client.analyzeImages(cfg, "Describe this", listOf(img))
        assertEquals(null, res.replyText)
        assertTrue(res.errorMessage.orEmpty().contains("Groq Vision API key is not configured"))
    }

    @Test
    fun sanitizeApiKey_stripsBearerPrefixQuotesWhitespaceAndInvisibleChars() {
        val messy = "  \"Authorization: Bearer sk-or-v1-abc123\u200B\" \n "
        assertEquals("sk-or-v1-abc123", ChatVisionClient.sanitizeApiKey(messy))
        assertEquals("gsk_xyz999", ChatVisionClient.sanitizeApiKey("Bearer gsk_xyz999"))
    }
}
