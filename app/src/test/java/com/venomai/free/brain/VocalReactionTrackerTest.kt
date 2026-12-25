package com.venomai.free.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VocalReactionTrackerTest {

    @Test
    fun ringBuffer_enforcesWindowOfFiveAndZeroDuplicates() {
        val tracker = VocalReactionTracker(windowSize = 5)
        tracker.record("aww")
        tracker.record("oho!")
        tracker.record("hmmm")
        tracker.record("yayy!")
        tracker.record("oh no")
        assertEquals(listOf("aww", "oho", "hmmm", "yayy", "oh_no"), tracker.recentReactions())
        assertTrue(tracker.isRecentlyUsed("aww"))

        // 6th reaction evicts oldest ("aww")
        tracker.record("ruko na")
        assertEquals(5, tracker.recentReactions().size)
        assertFalse(tracker.isRecentlyUsed("aww"))
        assertTrue(tracker.isRecentlyUsed("ruko_na"))

        // Re-recording an existing reaction moves it to tail with zero duplicates
        tracker.record("hmmm")
        val afterDedupe = tracker.recentReactions()
        assertEquals(5, afterDedupe.size)
        assertEquals(afterDedupe.size, afterDedupe.toSet().size)
        assertEquals("hmmm", afterDedupe.last())
    }

    @Test
    fun recordFromAssistantText_detectsAllFiveGroupsWithoutFalsePositives() {
        val tracker = VocalReactionTracker(windowSize = 5)
        assertTrue(tracker.recordFromAssistantText("That is an awesome feature!").isEmpty())

        val matched = tracker.recordFromAssistantText("Aww, really? Oh no, ruko na — wahh!")
        assertTrue("aww" in matched)
        assertTrue("really" in matched)
        assertTrue("oh_no" in matched)
        assertTrue("ruko_na" in matched)
        assertTrue("wahh" in matched)
        assertEquals(5, tracker.recentReactions().size)

        // Ensure "arre yaar" matches caring_empathy instead of generic "arre"
        tracker.reset()
        val empathyOnly = tracker.recordFromAssistantText("Arre yaar, tension mat lo.")
        assertEquals(listOf("arre_yaar"), empathyOnly)
    }

    @Test
    fun buildAvoidRepeatDirective_listsUsedReactionsAndSuggestsFreshGroup() {
        val tracker = VocalReactionTracker(windowSize = 5)
        assertNull(tracker.buildAvoidRepeatDirective())

        tracker.record("aww")
        tracker.record("hayye")
        val directive = tracker.buildAvoidRepeatDirective()
        assertNotNull(directive)
        assertTrue(directive!!.contains("VOCAL ANTI-REPEAT"))
        assertTrue(directive.contains("aww"))
        assertTrue(directive.contains("hayye"))
        assertTrue(directive.contains("last 5 window"))
        assertTrue(directive.contains("Excited & Happy"))
    }

    @Test
    fun reset_clearsWindowCleanly() {
        val tracker = VocalReactionTracker(windowSize = 5)
        tracker.record("omg!")
        tracker.record("achha ji?")
        assertEquals(2, tracker.recentReactions().size)

        tracker.reset()
        assertTrue(tracker.recentReactions().isEmpty())
        assertFalse(tracker.isRecentlyUsed("omg"))
        assertNull(tracker.buildAvoidRepeatDirective())
    }
}
