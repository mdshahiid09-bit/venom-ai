package com.venomai.free.overlay

import com.venomai.free.overlay.edge.EdgeGlowStateGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeVisionOverlayGuardTest {

    @Test
    fun reuseAttachedOverlay_requiresBothViewAndAttachment() {
        assertTrue(EdgeGlowStateGuard.shouldReuseAttachedOverlay(hasExistingView = true, isAttachedToWindow = true))
        assertFalse(EdgeGlowStateGuard.shouldReuseAttachedOverlay(hasExistingView = true, isAttachedToWindow = false))
        assertFalse(EdgeGlowStateGuard.shouldReuseAttachedOverlay(hasExistingView = false, isAttachedToWindow = true))
    }

    @Test
    fun syncShowHide_isStrictlyEdgeTriggered() {
        assertTrue(EdgeGlowStateGuard.shouldCallShow(shouldShowGlowNow = true, isCurrentlyShowing = false))
        assertFalse(EdgeGlowStateGuard.shouldCallShow(shouldShowGlowNow = true, isCurrentlyShowing = true))
        assertTrue(EdgeGlowStateGuard.shouldCallHide(shouldShowGlowNow = false, isCurrentlyShowing = true))
        assertFalse(EdgeGlowStateGuard.shouldCallHide(shouldShowGlowNow = false, isCurrentlyShowing = false))
    }

    @Test
    fun showToken_doesNotChurnOnRepeatedPersistentShowCalls() {
        assertFalse(
            EdgeGlowStateGuard.shouldAdvanceShowToken(
                alreadyShowingAttached = true,
                durationMs = 0L,
                overrideChanged = false
            )
        )
        assertTrue(
            EdgeGlowStateGuard.shouldAdvanceShowToken(
                alreadyShowingAttached = false,
                durationMs = 0L,
                overrideChanged = false
            )
        )
        assertTrue(
            EdgeGlowStateGuard.shouldAdvanceShowToken(
                alreadyShowingAttached = true,
                durationMs = 0L,
                overrideChanged = true
            )
        )
        assertTrue(
            EdgeGlowStateGuard.shouldAdvanceShowToken(
                alreadyShowingAttached = true,
                durationMs = 4000L,
                overrideChanged = false
            )
        )
    }
}
