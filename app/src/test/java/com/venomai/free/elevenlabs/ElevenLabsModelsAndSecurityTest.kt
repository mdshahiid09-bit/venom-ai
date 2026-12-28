package com.venomai.free.elevenlabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private class FakeElevenLabsVault : ElevenLabsSecretVault {
    val keys = mutableMapOf<String, String>()
    val configs = mutableMapOf<String, String>()
    val warnings = mutableMapOf<String, String>()
    val deletedFiles = mutableSetOf<String>()
    var failNextWrite = false

    override fun readApiKey(accountId: String): String? = keys[file(accountId)]
    override fun writeApiKey(accountId: String, apiKey: String): Boolean {
        if (failNextWrite) {
            failNextWrite = false
            warnings[file(accountId)] = "Keystore decrypt failed; file deleted."
            keys.remove(file(accountId))
            configs.remove(file(accountId))
            return false
        }
        if (apiKey.isEmpty()) keys.remove(file(accountId)) else keys[file(accountId)] = apiKey
        return true
    }

    override fun readConfigJson(accountId: String): String? = configs[file(accountId)]
    override fun writeConfigJson(accountId: String, configJson: String): Boolean {
        configs[file(accountId)] = configJson
        return true
    }

    override fun deleteAccountVault(accountId: String): Boolean {
        val f = file(accountId)
        deletedFiles.add(f)
        keys.remove(f)
        configs.remove(f)
        warnings.remove(f)
        return true
    }

    override fun consumeKeystoreFailureMessage(accountId: String): String? = warnings.remove(file(accountId))

    private fun file(accountId: String) = ElevenLabsSecretVault.vaultFileNameFor(accountId)
}

class ElevenLabsModelsAndSecurityTest {

    @Test
    fun modelWhitelistAllowsOnlyFlashV25AndMultilingualV2() {
        assertEquals("eleven_flash_v2_5", ElevenLabsModelWhitelist.DEFAULT_MODEL_ID)
        assertTrue(ElevenLabsModelWhitelist.isAllowed("eleven_flash_v2_5"))
        assertTrue(ElevenLabsModelWhitelist.isAllowed("eleven_multilingual_v2"))
        assertFalse(ElevenLabsModelWhitelist.isAllowed("eleven_turbo_v2"))
        assertFalse(ElevenLabsModelWhitelist.isAllowed("eleven_monolingual_v1"))
        assertFalse(ElevenLabsModelWhitelist.isAllowed("eleven_v3"))
        assertFalse(ElevenLabsModelWhitelist.isAllowed(""))
        assertEquals("eleven_flash_v2_5", ElevenLabsModelWhitelist.validateOrDefault("bad_model"))

        var threw = false
        try {
            ElevenLabsModelWhitelist.requireAllowed("eleven_turbo_v2_5")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Non-whitelisted model must throw", threw)
    }

    @Test
    fun wsUrlUsesPcm24kAutoModeInactivityTimeoutAndNeverContainsKey() {
        val secretKey = "sk_test_super_secret_1234567890"
        val url = ElevenLabsUrlBuilder.buildStreamInputUrl("JBFqnCBsd6RMkjVDRZzb", "eleven_flash_v2_5")
        assertTrue(url.startsWith("wss://api.elevenlabs.io/v1/text-to-speech/JBFqnCBsd6RMkjVDRZzb/stream-input?"))
        assertTrue(url.contains("model_id=eleven_flash_v2_5"))
        assertTrue(url.contains("output_format=pcm_24000"))
        assertTrue(url.contains("auto_mode=true"))
        assertTrue(url.contains("inactivity_timeout=180"))
        assertFalse(url.contains("pcm_44100"))
        assertFalse(url.contains("mp3"))
        assertFalse(url.contains("xi_api_key"))
        assertFalse(url.contains("xi-api-key"))
        assertFalse(url.contains("api_key"))
        assertFalse(url.contains(secretKey))

        val initFrame = ElevenLabsWsPayloadBuilder.buildInitMessage(
            ElevenLabsVoiceSettings(stability = 0.6f, similarityBoost = 0.8f, speed = 1.5f, style = 0.2f, useSpeakerBoost = true)
        )
        assertFalse(initFrame.contains("xi_api_key"))
        assertFalse(initFrame.contains("xi-api-key"))
        assertTrue(initFrame.contains("\"speed\":1.2")) // clamped to 0.7..1.2
    }

    @Test
    fun keyMaskingAndRedactionNeverExposeFullKey() {
        val key = "sk_live_abcdef1234567890WXYZ"
        assertEquals("WXYZ", ElevenLabsKeyMasker.last4(key))
        assertEquals("••••WXYZ", ElevenLabsKeyMasker.mask(key))
        assertEquals("••••", ElevenLabsKeyMasker.mask("abcd"))
        assertEquals("••••", ElevenLabsKeyMasker.mask("ab"))
        assertEquals("", ElevenLabsKeyMasker.mask("   "))

        val redacted = ElevenLabsKeyMasker.redactSecrets(
            "Failed with xi-api-key: $key and token sk_otherSecret999999?key=abc123",
            secretKey = key
        )
        assertFalse(redacted.contains(key))
        assertFalse(redacted.contains("sk_otherSecret999999"))
        assertFalse(redacted.contains("abc123"))

        val err = ElevenLabsErrorMapper.fromHttpResponse(
            httpCode = 401,
            responseBody = """{"detail":{"status":"invalid_api_key","message":"Bad key $key"}}""",
            secretKey = key
        )
        assertEquals(ElevenLabsErrorKind.INVALID_KEY, err.kind)
        assertFalse(err.userMessage.contains(key))
        assertFalse(err.toString().contains(key))
    }

    @Test
    fun errorMapperParsesBodyInsteadOfGuessingStatusCodeAlone() {
        val quotaOn401 = ElevenLabsErrorMapper.fromHttpResponse(
            httpCode = 401,
            responseBody = """{"detail":{"status":"quota_exceeded","message":"This request exceeds your quota"}}"""
        )
        assertEquals(ElevenLabsErrorKind.QUOTA_EXHAUSTED, quotaOn401.kind)

        val missingPermOn401 = ElevenLabsErrorMapper.fromHttpResponse(
            httpCode = 401,
            responseBody = """{"detail":{"status":"missing_permissions","message":"The API key lacks the permission user_read"}}"""
        )
        assertEquals(ElevenLabsErrorKind.MISSING_PERMISSION, missingPermOn401.kind)
        assertTrue(ElevenLabsErrorMapper.isQuotaPermissionMissing(missingPermOn401))

        val paid402 = ElevenLabsErrorMapper.fromHttpResponse(
            httpCode = 402,
            responseBody = """{"detail":{"status":"paid_plan_required","message":"Free users cannot use library voices via the API."}}"""
        )
        assertEquals(ElevenLabsErrorKind.PAID_PLAN_REQUIRED, paid402.kind)

        val notFound = ElevenLabsErrorMapper.fromHttpResponse(
            httpCode = 404,
            responseBody = """{"detail":{"status":"voice_not_found","message":"A voice with the ID does not exist."}}""",
            isVoiceLookupEndpoint = true
        )
        assertEquals(ElevenLabsErrorKind.VOICE_NOT_FOUND, notFound.kind)

        val rateLimit = ElevenLabsErrorMapper.fromHttpResponse(
            httpCode = 429,
            responseBody = """{"detail":{"status":"too_many_concurrent_requests","message":"Too many requests"}}"""
        )
        assertEquals(ElevenLabsErrorKind.RATE_LIMIT, rateLimit.kind)

        val net = ElevenLabsErrorMapper.fromThrowable(IOException("timeout"))
        assertEquals(ElevenLabsErrorKind.NETWORK, net.kind)
    }

    @Test
    fun profileCrudAndDeletingActiveProfileTurnsToggleOff() {
        val vault = FakeElevenLabsVault()
        val repo = ElevenLabsConfigRepository(vault)
        repo.setActiveAccount("uid_alice")
        assertTrue(repo.saveApiKey("sk_alice_key_1234").isSuccess)

        val added1 = repo.addProfile("Hindi Fast", "voiceA1234", "Ananya", "eleven_flash_v2_5", profileId = "p1").getOrThrow()
        assertEquals("p1", added1.activeProfileId)
        assertFalse(added1.enabled)
        // Cannot enable before synthesis validation
        assertTrue(repo.setEnabled(true).isFailure)

        assertTrue(repo.markProfileValidated("p1", "eleven_flash_v2_5", validatedAtMs = 100L).isSuccess)
        assertTrue(repo.setEnabled(true).getOrThrow().enabled)

        // Add second profile without activating so p1 stays active
        repo.addProfile("English Multi", "voiceB5678", "Maya", "eleven_multilingual_v2", activateImmediately = false, profileId = "p2").getOrThrow()
        assertEquals(2, repo.currentConfig().profiles.size)

        // Rename p2
        repo.renameProfile("p2", "Studio Maya").getOrThrow()
        assertEquals("Studio Maya", repo.currentConfig().profiles.first { it.id == "p2" }.name)

        // Delete non-active profile keeps toggle ON
        val nonActiveDel = repo.deleteProfile("p2").getOrThrow()
        assertFalse(nonActiveDel.turnedOff)
        assertTrue(repo.currentConfig().enabled)

        // Delete active profile turns toggle OFF and tells user
        val activeDel = repo.deleteProfile("p1").getOrThrow()
        assertTrue(activeDel.turnedOff)
        assertFalse(repo.currentConfig().enabled)
        assertTrue(activeDel.message.contains("OFF"))
    }

    @Test
    fun perAccountIsolationAndLogoutDeletionAndNoPlaintextFallback() {
        val vault = FakeElevenLabsVault()
        val fileA = ElevenLabsSecretVault.vaultFileNameFor("uid_account_A")
        val fileB = ElevenLabsSecretVault.vaultFileNameFor("uid_account_B")
        assertNotEquals(fileA, fileB)
        assertTrue(fileA.startsWith(ElevenLabsSecretVault.VAULT_FILE_PREFIX))
        assertFalse(fileA.contains("uid_account_A"))

        val repo = ElevenLabsConfigRepository(vault)
        repo.setActiveAccount("uid_account_A")
        repo.saveApiKey("sk_aaaa_1111")
        repo.addProfile("Alice", "voiceAlice1", profileId = "pa")

        // Switch to account B: must NOT see A's key or profile
        repo.setActiveAccount("uid_account_B")
        assertFalse(repo.hasApiKey())
        assertTrue(repo.currentConfig().profiles.isEmpty())
        repo.saveApiKey("sk_bbbb_2222")

        // Delete A (simulating logout of A) — leaves B completely intact
        assertTrue(repo.clearAndDeleteAccount("uid_account_A"))
        assertTrue(fileA in vault.deletedFiles)
        assertNull(vault.keys[fileA])
        assertEquals("sk_bbbb_2222", vault.keys[fileB])

        // Simulate keystore write failure — must clear key and disable, never retain plaintext
        vault.failNextWrite = true
        val failedSave = repo.saveApiKey("sk_should_fail_9999")
        assertTrue(failedSave.isFailure)
        assertFalse(repo.hasApiKey())
        assertFalse(repo.currentConfig().enabled)
        assertTrue(repo.keystoreWarning()?.contains("Keystore") == true)
    }
}
