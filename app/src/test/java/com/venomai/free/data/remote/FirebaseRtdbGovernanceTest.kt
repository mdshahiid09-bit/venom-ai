package com.venomai.free.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseRtdbGovernanceTest {

    @Test
    fun parseUserGovernanceMap_supportsAdminNestedDirectPushAndAliases() {
        val raw = mapOf(
            "banned" to true,
            "banReason" to "Policy violation",
            "banSupportUrl" to "https://example.com/support",
            "warningNotice" to "Please update your app",
            "directPush" to mapOf(
                "id" to "push_42",
                "title" to "Bonus Unlocked",
                "message" to "Enjoy 3 extra days!",
                "sentAtMs" to 123456789L
            )
        )
        val parsed = RtdbPayloadMapper.parseUserGovernanceMap("uid_1", raw)
        assertTrue(parsed.banned)
        assertEquals("Policy violation", parsed.banReason)
        assertEquals("https://example.com/support", parsed.supportUrl)
        assertEquals("Please update your app", parsed.warningMessage)
        assertTrue(parsed.warningId.isNotBlank())
        assertEquals("push_42", parsed.directPushId)
        assertEquals("Bonus Unlocked", parsed.directPushTitle)
        assertEquals("Enjoy 3 extra days!", parsed.directPushMessage)
        assertEquals(123456789L, parsed.updatedAtMs)
    }

    @Test
    fun parseUserGovernanceMap_preservesCanonicalFlatFields() {
        val raw = mapOf(
            "uid" to "uid_2",
            "supportUrl" to "https://canonical.example/help",
            "warningMessage" to "Canonical warning",
            "warningId" to "w_99",
            "directPushId" to "dp_99",
            "directPushTitle" to "Flat Title",
            "directPushMessage" to "Flat Message",
            "updatedAtMs" to 987654321L
        )
        val parsed = RtdbPayloadMapper.parseUserGovernanceMap("uid_2", raw)
        assertEquals("https://canonical.example/help", parsed.supportUrl)
        assertEquals("Canonical warning", parsed.warningMessage)
        assertEquals("w_99", parsed.warningId)
        assertEquals("dp_99", parsed.directPushId)
        assertEquals("Flat Title", parsed.directPushTitle)
        assertEquals("Flat Message", parsed.directPushMessage)
        assertEquals(987654321L, parsed.updatedAtMs)
    }
}
