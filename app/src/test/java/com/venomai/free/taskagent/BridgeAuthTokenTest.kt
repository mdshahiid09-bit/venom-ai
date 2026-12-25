package com.venomai.free.taskagent

import com.venomai.free.terminal.VenomBridgeService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeAuthTokenTest {
    @Test
    fun generateAuthToken_returns64HexCsprngChars() {
        val t1 = VenomBridgeService.generateAuthToken()
        val t2 = VenomBridgeService.generateAuthToken()
        assertEquals(64, t1.length)
        assertEquals(64, t2.length)
        assertTrue(t1.matches(Regex("^[0-9a-f]{64}$")))
        assertTrue(t2.matches(Regex("^[0-9a-f]{64}$")))
        assertNotEquals(t1, t2)
    }

    @Test
    fun authToken_defaultsEmptyWhenServiceNotLaunched() {
        assertEquals("", VenomBridgeService.authToken())
    }
}
