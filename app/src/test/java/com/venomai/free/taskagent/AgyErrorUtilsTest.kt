package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyErrorUtilsTest {

    @Test
    fun `strips truncated AGY_ERROR raw json and preserves details`() {
        val raw = """
            Something went wrong with the task.
            AGY_ERROR: {"short_error":"invalid request payload
        """.trimIndent()

        val parsed = AgyErrorUtils.parseAgyError(raw)
        assertFalse(parsed.isSafetyBlocked)
        assertFalse(parsed.shouldResetSession)
        assertEquals("Task Error", parsed.title)
        assertEquals("Something went wrong with the task.", parsed.summary)
        assertFalse(parsed.summary.contains("AGY_ERROR"))
        assertFalse(parsed.summary.contains("short_error"))
        assertTrue(parsed.rawDetails.contains("AGY_ERROR"))
    }

    @Test
    fun `converts markdown links inside non-safety errors to clean readable text`() {
        val raw = "Quota limit reached. Check [billing docs](https://example.com/billing) for details."
        val parsed = AgyErrorUtils.parseAgyError(raw)
        assertEquals("Quota limit reached. Check billing docs for details.", parsed.summary)
        assertFalse(parsed.summary.contains("https://example.com"))
    }

    @Test
    fun `safety filter errors trigger fail-fast session reset with calm Hinglish message`() {
        val samples = listOf(
            "Request blocked by content safety filters. Review our [Prohibited Use policy](https://policies.google.com/terms).",
            """Error 400: {"reason":"SAFETY","message":"blocked"}""",
            "Model rejected prompt due to Prohibited Use policy AGY_ERROR: {\"short_error\":\"SAFETY"
        )
        samples.forEach { sample ->
            val parsed = AgyErrorUtils.parseAgyError(sample)
            assertTrue("Expected safety block for: $sample", parsed.isSafetyBlocked)
            assertTrue("Expected session reset for: $sample", parsed.shouldResetSession)
            assertTrue(AgyErrorUtils.isPermanentNonRetryableError(400, sample))
            assertEquals("Request Blocked", parsed.title)
            assertFalse(parsed.summary.contains("AGY_ERROR"))
            assertTrue(parsed.summary.contains("reset", ignoreCase = true))
        }
    }

    @Test
    fun `transient network timeout stays retryable and does not reset session`() {
        val raw = "Connection timed out while contacting bridge server."
        val parsed = AgyErrorUtils.parseAgyError(raw)
        assertFalse(parsed.isSafetyBlocked)
        assertFalse(parsed.shouldResetSession)
        assertFalse(AgyErrorUtils.isPermanentNonRetryableError(504, raw))
        assertTrue(AgyErrorUtils.isPermanentNonRetryableError(400, "Bad request"))
        assertTrue(AgyErrorUtils.isPermanentNonRetryableError(401, "Unauthorized"))
    }
}
