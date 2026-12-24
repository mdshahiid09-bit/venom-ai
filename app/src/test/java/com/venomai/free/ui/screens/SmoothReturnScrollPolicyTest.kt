package com.venomai.free.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothReturnScrollPolicyTest {

    @Test
    fun topOrShallowScroll_doesNotAutoScroll() {
        assertFalse(SmoothReturnScrollPolicy.shouldAutoScrollToTop(currentScrollPx = 0, maxScrollPx = 1200))
        assertFalse(SmoothReturnScrollPolicy.shouldAutoScrollToTop(currentScrollPx = 250, maxScrollPx = 1200))
        assertFalse(SmoothReturnScrollPolicy.shouldAutoScrollToTop(currentScrollPx = 400, maxScrollPx = 1200))
    }

    @Test
    fun deepScrollPastBottomHalf_triggersAutoScroll() {
        assertTrue(SmoothReturnScrollPolicy.shouldAutoScrollToTop(currentScrollPx = 600, maxScrollPx = 1200))
        assertTrue(SmoothReturnScrollPolicy.shouldAutoScrollToTop(currentScrollPx = 1100, maxScrollPx = 1200))
    }

    @Test
    fun zeroMaxScroll_neverAutoScrolls() {
        assertFalse(SmoothReturnScrollPolicy.shouldAutoScrollToTop(currentScrollPx = 500, maxScrollPx = 0))
    }
}
