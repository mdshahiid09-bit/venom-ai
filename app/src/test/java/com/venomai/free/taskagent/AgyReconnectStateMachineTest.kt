package com.venomai.free.taskagent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyReconnectStateMachineTest {

    @Test
    fun bridgeComesUpAtThreeSeconds_becomesAuthenticatedWithNoRestart() = runBlocking {
        var starts = 0
        var restarts = 0
        var probes = 0
        val outcome = AgyAuthPersistenceMirror.runBoundedReconnect(
            hasSavedSession = true,
            backoffDelaysMs = listOf(500L, 1000L, 1500L, 3000L),
            ensureBridgeStarted = { starts++ },
            restartBridge = { restarts++ },
            probeStatus = {
                probes++
                if (probes < 3) AgyBridgeStatus(bridgeOnline = false, authenticated = false, errorMessage = "Connection refused")
                else AgyBridgeStatus(bridgeOnline = true, authenticated = true, accountEmail = "dev@example.com")
            },
            delayFn = {}
        )
        assertEquals(1, starts)
        assertEquals(0, restarts)
        assertEquals(AgySessionAuthState.AUTHENTICATED, outcome.finalState)
        assertFalse(outcome.reconnectFailed)
        assertFalse(AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(outcome.finalState))
    }

    @Test
    fun bridgeTimesOut_triggersOneAutoRestartThenShowsRetryLogsPill() = runBlocking {
        var starts = 0
        var restarts = 0
        val outcome = AgyAuthPersistenceMirror.runBoundedReconnect(
            hasSavedSession = true,
            backoffDelaysMs = listOf(100L, 200L, 300L),
            ensureBridgeStarted = { starts++ },
            restartBridge = { restarts++ },
            probeStatus = {
                AgyBridgeStatus(bridgeOnline = false, authenticated = false, errorMessage = "Connection refused on :8787")
            },
            delayFn = {}
        )
        assertEquals(1, starts)
        assertEquals(1, restarts)
        assertTrue(outcome.reconnectFailed)
        assertEquals(AgySessionAuthState.BOOTING_WITH_SAVED_SESSION, outcome.finalState)
        assertTrue(outcome.failureReason.contains("Connection refused"))
        // Must NOT falsely show Sign in with Google!
        assertFalse(AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(outcome.finalState))
    }

    @Test
    fun liveBridgeReturnsExplicit401_transitionsImmediatelyToExpired() = runBlocking {
        var restarts = 0
        val outcome = AgyAuthPersistenceMirror.runBoundedReconnect(
            hasSavedSession = true,
            backoffDelaysMs = listOf(500L, 1000L, 2000L),
            ensureBridgeStarted = {},
            restartBridge = { restarts++ },
            probeStatus = {
                AgyBridgeStatus(bridgeOnline = true, authenticated = false, errorMessage = "401 Unauthorized: session expired")
            },
            delayFn = {}
        )
        assertEquals(0, restarts)
        assertFalse(outcome.reconnectFailed)
        assertEquals(AgySessionAuthState.EXPIRED, outcome.finalState)
        assertTrue(AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(outcome.finalState))
    }
}
