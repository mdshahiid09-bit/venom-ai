package com.venomai.free.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserSelfSyncPayloadTest {

    private val forbiddenPrivilegedKeys = setOf(
        "planTier",
        "plan",
        "planLabel",
        "banned",
        "banReason",
        "banSupportUrl",
        "supportUrl",
        "expiresAtMs",
        "warningNotice",
        "warningMessage",
        "warningId",
        "directPush",
        "directPushTitle",
        "directPushMessage",
        "directPushId",
        "licenseKey",
        "licenseKeyId",
        "licenseStatus",
        "isAdmin",
        "updatedAtMs"
    )

    private val allowedSafeKeys = setOf(
        "uid",
        "email",
        "displayName",
        "photoUrl",
        "boundDeviceId",
        "appVersion",
        "lastActiveAtMs",
        "geminiKeyConfigured",
        "geminiKeyPreview",
        "encryptedGeminiApiKey"
    )

    @Test
    fun paidUserSelfSyncPayload_excludesAllPrivilegedBillingAndGovernanceFields() {
        val paidRecord = RemoteUserAccountRecord(
            uid = "user_123",
            email = "member@example.com",
            displayName = "Member",
            photoUrl = "https://example.com/a.png",
            planTier = "MAX",
            planLabel = "Max",
            licenseKeyId = "VNM-MAX-999",
            licenseStatus = "ACTIVE",
            expiresAtMs = 1_900_000_000_000L,
            geminiKeyConfigured = true,
            geminiKeyPreview = "AIza...1234",
            encryptedGeminiApiKey = "enc_blob",
            boundDeviceId = "dev_abc",
            appVersion = "1.0.355"
        )

        val payload = FirebaseRtdbRepository.buildSafeUserSelfSyncPayload(
            cleanUid = "user_123",
            record = paidRecord,
            allowClearApiKey = false,
            nowMs = 1_750_000_000_000L
        )

        forbiddenPrivilegedKeys.forEach { key ->
            assertFalse("Client payload must NOT contain privileged key '$key'", payload.containsKey(key))
        }
        assertTrue("All payload keys must be in allowed safe set", allowedSafeKeys.containsAll(payload.keys))
        assertEquals("user_123", payload["uid"])
        assertEquals(1_750_000_000_000L, payload["lastActiveAtMs"])
        assertEquals(true, payload["geminiKeyConfigured"])
        assertEquals("enc_blob", payload["encryptedGeminiApiKey"])
    }

    @Test
    fun freeUserWithoutApiKey_omitsEncryptedKeyFieldsAndPrivilegedKeys() {
        val freeRecord = RemoteUserAccountRecord(
            uid = "free_456",
            email = "free@example.com",
            displayName = "Free User",
            planTier = "FREE",
            geminiKeyConfigured = false,
            encryptedGeminiApiKey = "",
            boundDeviceId = "dev_xyz",
            appVersion = "1.0.355"
        )

        val payload = FirebaseRtdbRepository.buildSafeUserSelfSyncPayload(
            cleanUid = "free_456",
            record = freeRecord,
            allowClearApiKey = false,
            nowMs = 1_750_000_000_123L
        )

        assertEquals(
            setOf("uid", "email", "displayName", "photoUrl", "boundDeviceId", "appVersion", "lastActiveAtMs"),
            payload.keys
        )
        forbiddenPrivilegedKeys.forEach { key ->
            assertFalse(payload.containsKey(key))
        }
    }
}
