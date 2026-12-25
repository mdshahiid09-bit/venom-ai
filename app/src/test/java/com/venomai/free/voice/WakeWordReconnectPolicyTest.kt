package com.venomai.free.voice

import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.viewmodel.isLiveSessionActiveOrConnecting
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordReconnectPolicyTest {
    @Test
    fun isLiveSessionActiveOrConnecting_includesConnectingAndReconnecting() {
        assertTrue(isLiveSessionActiveOrConnecting(LiveConnectionState.CONNECTING))
        assertTrue(isLiveSessionActiveOrConnecting(LiveConnectionState.RECONNECTING))
        assertTrue(isLiveSessionActiveOrConnecting(LiveConnectionState.LISTENING))
        assertTrue(isLiveSessionActiveOrConnecting(LiveConnectionState.SPEAKING))
        assertTrue(isLiveSessionActiveOrConnecting(LiveConnectionState.THINKING))
        assertTrue(isLiveSessionActiveOrConnecting(LiveConnectionState.INTERRUPTED))
    }

    @Test
    fun isLiveSessionActiveOrConnecting_excludesIdleAndError() {
        assertFalse(isLiveSessionActiveOrConnecting(LiveConnectionState.IDLE))
        assertFalse(isLiveSessionActiveOrConnecting(LiveConnectionState.ERROR))
    }
}
