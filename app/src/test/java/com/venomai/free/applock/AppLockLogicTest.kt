package com.venomai.free.applock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppLockLogicTest {

    @Test
    fun hashPin_isDeterministicSaltedSha256AndTrimsWhitespace() {
        val h1 = AppLockCrypto.hashPin("1234")
        val h2 = AppLockCrypto.hashPin("  1234  ")
        val h3 = AppLockCrypto.hashPin("4321")
        assertEquals(64, h1.length)
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
    }

    @Test
    fun autoLockTimeout_fromIdMapsKnownValuesAndDefaultsToImmediate() {
        assertEquals(AutoLockTimeout.IMMEDIATE, AutoLockTimeout.fromId("immediate"))
        assertEquals(AutoLockTimeout.ONE_MIN, AutoLockTimeout.fromId("one_min"))
        assertEquals(AutoLockTimeout.FIVE_MIN, AutoLockTimeout.fromId("five_min"))
        assertEquals(AutoLockTimeout.SCREEN_OFF, AutoLockTimeout.fromId("screen_off"))
        assertEquals(AutoLockTimeout.IMMEDIATE, AutoLockTimeout.fromId("unknown"))
        assertEquals(AutoLockTimeout.IMMEDIATE, AutoLockTimeout.fromId(null))
    }
}
