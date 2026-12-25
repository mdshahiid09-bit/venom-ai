package com.venomai.free.ui

import com.venomai.free.taskagent.AgySessionRecord
import com.venomai.free.ui.components.VenomCodeAttachmentValidator
import com.venomai.free.ui.components.groupSessionsByDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class VenomCodeUiHelpersTest {

    @Test
    fun `groupSessionsByDate splits pinned, today, yesterday, prev7, and older`() {
        val tz = TimeZone.getTimeZone("UTC")
        val now = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 25, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val day = 86_400_000L
        val sessions = listOf(
            AgySessionRecord(id = "pin", title = "Pinned Chat", pinned = true, updatedAtMs = now - 20 * day),
            AgySessionRecord(id = "t1", title = "Today Chat", updatedAtMs = now - 3_600_000L),
            AgySessionRecord(id = "y1", title = "Yesterday Chat", updatedAtMs = now - day),
            AgySessionRecord(id = "w1", title = "Week Chat", updatedAtMs = now - 4 * day),
            AgySessionRecord(id = "o1", title = "Old Chat", updatedAtMs = now - 15 * day)
        )

        val groups = groupSessionsByDate(sessions, nowMs = now, timeZone = tz)
        assertEquals(listOf("Pinned", "Today", "Yesterday", "Previous 7 Days", "Older"), groups.map { it.label })
        assertEquals(listOf("pin"), groups[0].sessions.map { it.id })
        assertEquals(listOf("t1"), groups[1].sessions.map { it.id })
        assertEquals(listOf("y1"), groups[2].sessions.map { it.id })
        assertEquals(listOf("w1"), groups[3].sessions.map { it.id })
        assertEquals(listOf("o1"), groups[4].sessions.map { it.id })
    }

    @Test
    fun `groupSessionsByDate returns empty list for no sessions`() {
        assertTrue(groupSessionsByDate(emptyList()).isEmpty())
    }

    @Test
    fun `attachment validator classifies pdf, code, and rejects empty or oversized or apk`() {
        assertTrue(VenomCodeAttachmentValidator.isPdfFile("spec.pdf", "application/octet-stream"))
        assertTrue(VenomCodeAttachmentValidator.isCodeFile("Main.kt", "application/octet-stream"))
        assertFalse(VenomCodeAttachmentValidator.isCodeFile("photo.png", "image/png"))

        assertNotNull(VenomCodeAttachmentValidator.validate("empty.kt", "text/plain", 0L, isImage = false))
        assertNotNull(VenomCodeAttachmentValidator.validate("app.apk", "application/vnd.android.package-archive", 1024L, isImage = false))
        assertNotNull(VenomCodeAttachmentValidator.validate("huge.png", "image/png", 20L * 1024 * 1024, isImage = true))
        assertNotNull(VenomCodeAttachmentValidator.validate("huge.pdf", "application/pdf", 20L * 1024 * 1024, isImage = false))

        assertNull(VenomCodeAttachmentValidator.validate("screen.kt", "text/plain", 4096L, isImage = false))
        assertNull(VenomCodeAttachmentValidator.validate("design.png", "image/png", 250_000L, isImage = true))
        assertNull(VenomCodeAttachmentValidator.validate("report.pdf", "application/pdf", 1024_000L, isImage = false))
    }
}
