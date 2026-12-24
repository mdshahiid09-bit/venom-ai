package com.venomai.free.data.tools

import com.venomai.free.data.live.GeminiLiveClient
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3ExpansionToolsTest {

    @Test
    fun phase3DeclaredToolsExistWithUnique82Count() {
        val names = GeminiLiveClient.buildAllToolsJsonArray()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }

        assertEquals(103, names.size)
        assertEquals(103, names.distinct().size)
        assertTrue("get_calendar_agenda" in names)
        assertTrue("morning_daily_briefing" in names)
        assertTrue("focus_pomodoro_coach" in names)
        assertTrue("save_chat_or_meeting_summary_doc" in names)
        assertTrue("smart_voice_scheduled_reminder" in names)
        assertTrue("smart_thermal_cooling_guard" in names)
    }
}
