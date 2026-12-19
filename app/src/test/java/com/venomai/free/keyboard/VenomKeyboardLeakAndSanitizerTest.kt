package com.venomai.free.keyboard

import com.venomai.free.data.live.GeminiLiveClient
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomKeyboardLeakAndSanitizerTest {

    @Test
    fun `sanitizeKeyboardPayload strips leading meta labels and outer quotes safely`() {
        assertEquals(
            "Main 10 minute mein aa raha hoon.",
            VenomKeyboardBridge.sanitizeKeyboardPayload("Here is your message: \"Main 10 minute mein aa raha hoon.\"")
        )
        assertEquals(
            "I'm on my way, don't wait!",
            VenomKeyboardBridge.sanitizeKeyboardPayload("Reply: \"I'm on my way, don't wait!\"")
        )
        assertEquals(
            "See you tomorrow at 5 PM",
            VenomKeyboardBridge.sanitizeKeyboardPayload("Translated: “See you tomorrow at 5 PM”")
        )
        assertEquals(
            "Please meet me near the station",
            VenomKeyboardBridge.sanitizeKeyboardPayload("Message: Please meet me near the station")
        )
        assertEquals(
            "Hello bhai, kal milte hain",
            VenomKeyboardBridge.sanitizeKeyboardPayload("Here's the reply: Hello bhai, kal milte hain")
        )
    }

    @Test
    fun `sanitizeKeyboardPayload preserves real text and rejects empty meta-only payloads`() {
        assertEquals(
            "I'm coming now — please note: bring the keys.",
            VenomKeyboardBridge.sanitizeKeyboardPayload("I'm coming now — please note: bring the keys.")
        )
        assertEquals(
            "",
            VenomKeyboardBridge.sanitizeKeyboardPayload("Reply: \"\"")
        )
        assertEquals(
            "",
            VenomKeyboardBridge.sanitizeKeyboardPayload("Here is your message:   ")
        )
        assertEquals(
            LiveTypeGateResult.EMPTY_TEXT,
            VenomKeyboardBridge.enqueueLiveType(
                text = "Reply: \"\"",
                isPaidPlan = true
            )
        )
    }

    @Test
    fun `speaker echo window blocks while speaking and during 750ms tail`() {
        val t0 = 1_000_000L
        VenomKeyboardBridge.setAssistantSpeaking(true, nowMs = t0)
        assertTrue(VenomKeyboardBridge.isSpeakerEchoWindowActive(nowMs = t0 + 100L))
        assertTrue(VenomKeyboardBridge.isSpeakerEchoWindowActive(nowMs = t0 + 5_000L))

        val tEnd = 1_010_000L
        VenomKeyboardBridge.setAssistantSpeaking(false, nowMs = tEnd)
        assertTrue(VenomKeyboardBridge.isSpeakerEchoWindowActive(nowMs = tEnd + 200L))
        assertTrue(VenomKeyboardBridge.isSpeakerEchoWindowActive(nowMs = tEnd + 749L))
        assertFalse(VenomKeyboardBridge.isSpeakerEchoWindowActive(nowMs = tEnd + 750L))
        assertFalse(VenomKeyboardBridge.isSpeakerEchoWindowActive(nowMs = tEnd + 2_000L))
    }

    @Test
    fun `assistant live state updates do not leak or enqueue live type commands`() {
        VenomKeyboardBridge.setAssistantSpeaking(false, nowMs = 0L)
        VenomKeyboardBridge.updateLiveState {
            it.copy(statusBanner = "Haan main samajh gaya", errorText = null)
        }
        assertFalse(VenomKeyboardBridge.liveState.value.isTyping)
    }

    @Test
    fun `venom_keyboard_live_type tool schema enforces clean payload only rule`() {
        val arr = GeminiLiveClient.buildAllToolsJsonArray(includeGoogleSearch = false)
        val decls = arr.first().jsonObject["functionDeclarations"]!!.jsonArray
        val liveTypeDecl = decls
            .map { it.jsonObject }
            .first { it["name"]?.jsonPrimitive?.content == "venom_keyboard_live_type" }
        val textDesc = liveTypeDecl["parameters"]!!.jsonObject["properties"]!!
            .jsonObject["text"]!!.jsonObject["description"]!!.jsonPrimitive.content
        assertTrue(
            "Expected payload-only rule in text param description, got: $textDesc",
            textDesc.contains("NEVER", ignoreCase = true) &&
                textDesc.contains("filler", ignoreCase = true)
        )
    }
}
