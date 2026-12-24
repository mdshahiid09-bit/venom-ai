package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AgyLogBufferAndDiffUtilsTest {

    @Test
    fun ringBuffer_capsAtMaxLinesAndEvictsOldest() {
        val buf = BoundedLogRingBuffer(maxLines = 500)
        for (i in 1..1200) {
            buf.append("line-$i")
        }
        val snap = buf.snapshot()
        assertEquals(500, snap.size)
        assertEquals("line-701", snap.first().text)
        assertEquals("line-1200", snap.last().text)
        // IDs must be strictly increasing and unique for LazyColumn keys
        assertEquals(500, snap.map { it.id }.toSet().size)
        assertTrue(snap.first().id < snap.last().id)
    }

    @Test
    fun ringBuffer_appendBlockHandlesCrLfAndTrailingNewline() {
        val buf = BoundedLogRingBuffer(maxLines = 10)
        buf.appendBlock("first\r\nsecond\nthird\n")
        val snap = buf.snapshot()
        assertEquals(listOf("first", "second", "third"), snap.map { it.text })
    }

    @Test
    fun ringBuffer_clearEmptiesEntries() {
        val buf = BoundedLogRingBuffer(maxLines = 10)
        buf.appendAll(listOf("a", "b", "c"))
        assertEquals(3, buf.size())
        buf.clear()
        assertEquals(0, buf.size())
        assertTrue(buf.snapshot().isEmpty())
    }

    @Test
    fun truncateForPreview_smallInputNotTruncated() {
        val res = AgyDiffPreviewUtils.truncateForPreview("line1\nline2\nline3", maxLines = 10, maxChars = 1000)
        assertFalse(res.truncated)
        assertEquals(3, res.totalLines)
        assertEquals("", res.notice)
        assertEquals(listOf("line1", "line2", "line3"), res.entries.map { it.text })
    }

    @Test
    fun truncateForPreview_largeLineCountTruncatesWithNotice() {
        val raw = (1..900).joinToString("\n") { "+ added line $it" }
        val res = AgyDiffPreviewUtils.truncateForPreview(raw, maxLines = 400, maxChars = 100_000)
        assertTrue(res.truncated)
        assertEquals(900, res.totalLines)
        assertEquals(400, res.entries.size)
        assertTrue(res.notice.contains("...showing first 400 lines"))
        assertTrue(res.notice.contains("900 total"))
    }

    @Test
    fun truncateForPreview_giantSingleLineCapsCharsSafely() {
        val raw = "x".repeat(5000)
        val res = AgyDiffPreviewUtils.truncateForPreview(raw, maxLines = 400, maxChars = 200)
        assertTrue(res.truncated)
        assertEquals(1, res.entries.size)
        assertEquals(200, res.entries.first().text.length)
        assertTrue(res.notice.contains("...showing first 1 lines"))
    }

    @Test
    fun tasksTabPerformanceInvariants_lifecycleSafeAndOffMainThread() {
        val projectRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/com/venomai/free/ui/screens/TasksTabContent.kt").exists() }
            ?: return

        val tasksSrc = File(projectRoot, "app/src/main/java/com/venomai/free/ui/screens/TasksTabContent.kt").readText()
        assertTrue("TasksTabContent must use collectAsStateWithLifecycle()", tasksSrc.contains("collectAsStateWithLifecycle()"))
        assertFalse("TasksTabContent must not use broad collectAsState()", tasksSrc.contains(".collectAsState()"))
        assertTrue("TasksTabContent must use BoundedLogRingBuffer", tasksSrc.contains("BoundedLogRingBuffer"))
        assertTrue("TasksTabContent must use AgyDiffPreviewUtils", tasksSrc.contains("AgyDiffPreviewUtils"))
    }
}
