package com.venomai.free.buildstudio

import com.sun.net.httpserver.HttpServer
import com.venomai.free.brain.AIResponseValidator
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildStudioProviderClient
import com.venomai.free.buildstudio.providers.BuildStudioProviderVault
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.CustomAuthType
import com.venomai.free.buildstudio.providers.ProviderSlotConfig
import com.venomai.free.data.model.VenomSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class BuildStudioProvidersTest {

    private class InMemorySecretVault : BuildStudioProviderVault {
        private val keys = mutableMapOf<Pair<BuildTargetType, BuildProviderType>, String>()
        private val headers = mutableMapOf<Pair<BuildTargetType, BuildProviderType>, String>()

        override fun loadProviderApiKey(target: BuildTargetType, provider: BuildProviderType): String =
            keys[target to provider]?.trim().orEmpty()

        override fun saveProviderApiKey(target: BuildTargetType, provider: BuildProviderType, apiKey: String) {
            keys[target to provider] = apiKey.trim()
        }

        override fun loadCustomHeaders(target: BuildTargetType, provider: BuildProviderType): String =
            headers[target to provider]?.trim().orEmpty()

        override fun saveCustomHeaders(target: BuildTargetType, provider: BuildProviderType, headersRaw: String) {
            headers[target to provider] = headersRaw.trim()
        }

        override fun allStoredSecrets(): List<String> =
            keys.values.filter { it.length >= 6 }.distinct()
    }

    @Test
    fun websiteAndAndroidConfigurationsStayCompletelyIndependent() {
        val vault = InMemorySecretVault()
        vault.saveProviderApiKey(BuildTargetType.WEBSITE, BuildProviderType.GEMINI, "web-gemini-key-1234")
        vault.saveProviderApiKey(BuildTargetType.ANDROID, BuildProviderType.GROQ, "gsk_android_key_5678")

        var storage = BuildStudioAiConfigStorage()
        storage = storage
            .withUpdatedSettings(
                BuildTargetType.WEBSITE,
                storage.settingsFor(BuildTargetType.WEBSITE).copy(
                    primaryProvider = BuildProviderType.OPENROUTER,
                    automaticFallbackEnabled = false
                )
            )
            .withUpdatedSettings(
                BuildTargetType.ANDROID,
                storage.settingsFor(BuildTargetType.ANDROID).copy(
                    primaryProvider = BuildProviderType.GROQ,
                    automaticFallbackEnabled = true,
                    confirmBeforeFallbackSwitch = true
                )
            )
            .withUpdatedSlot(
                storage.slotFor(BuildTargetType.WEBSITE, BuildProviderType.OPENROUTER)
                    .copy(modelId = "anthropic/claude-sonnet-4", customModelName = "Website Claude")
            )

        assertEquals(BuildProviderType.OPENROUTER, storage.settingsFor(BuildTargetType.WEBSITE).primaryProvider)
        assertFalse(storage.settingsFor(BuildTargetType.WEBSITE).automaticFallbackEnabled)
        assertEquals(BuildProviderType.GROQ, storage.settingsFor(BuildTargetType.ANDROID).primaryProvider)
        assertTrue(storage.settingsFor(BuildTargetType.ANDROID).automaticFallbackEnabled)
        assertTrue(storage.settingsFor(BuildTargetType.ANDROID).confirmBeforeFallbackSwitch)
        assertEquals("", vault.loadProviderApiKey(BuildTargetType.WEBSITE, BuildProviderType.GROQ))
        assertEquals("", vault.loadProviderApiKey(BuildTargetType.ANDROID, BuildProviderType.GEMINI))
        assertEquals("Website Claude (anthropic/claude-sonnet-4)", storage.slotFor(BuildTargetType.WEBSITE, BuildProviderType.OPENROUTER).effectiveModelLabel())
    }

    @Test
    fun providerValidationAndCustomHeaderAuthChecksWork() {
        val client = BuildStudioProviderClient()
        val missingGeminiKey = client.validateConfig(
            slot = ProviderSlotConfig.defaultFor(BuildTargetType.WEBSITE, BuildProviderType.GEMINI),
            apiKey = "",
            customHeadersRaw = "",
            requireModel = true
        )
        assertFalse(missingGeminiKey.isValid)
        assertTrue(missingGeminiKey.errorMessage!!.contains("Voice", ignoreCase = true))

        val badHeader = client.validateConfig(
            slot = ProviderSlotConfig.defaultFor(BuildTargetType.ANDROID, BuildProviderType.CUSTOM).copy(
                baseUrl = "https://llm.local.test/v1",
                modelId = "coder-7b",
                customAuthType = CustomAuthType.NONE
            ),
            apiKey = "",
            customHeadersRaw = "InvalidHeaderWithoutColon",
            requireModel = true
        )
        assertFalse(badHeader.isValid)

        val validCustomNoAuth = client.validateConfig(
            slot = ProviderSlotConfig.defaultFor(BuildTargetType.ANDROID, BuildProviderType.CUSTOM).copy(
                baseUrl = "http://127.0.0.1:11434/v1",
                modelId = "qwen2.5-coder",
                customAuthType = CustomAuthType.NONE
            ),
            apiKey = "",
            customHeadersRaw = "X-Workspace: android-app",
            requireModel = true
        )
        assertTrue(validCustomNoAuth.isValid)
        assertEquals("android-app", validCustomNoAuth.parsedHeaders["X-Workspace"])
    }

    @Test
    fun strictSeparationNeverUsesGeminiLiveVoiceApiKeyForCodingGeneration() = runBlocking {
        // User has Gemini Live Voice key configured in VenomSettings, but NO Build Studio coding key
        val liveSettings = VenomSettings(apiKey = "AIzaSyLIVE_VOICE_ONLY_DO_NOT_USE")
        assertTrue(liveSettings.hasApiKey)

        val vault = InMemorySecretVault()
        val client = BuildStudioProviderClient()
        val executor = BuildStudioFallbackExecutor(client, vault, retryDelayMs = 0L)
        val config = BuildStudioAiConfigStorage()

        val outcome = executor.executeInference(
            config = config,
            target = BuildTargetType.WEBSITE,
            prompt = "Build landing page"
        )

        assertFalse(outcome.success)
        assertTrue(outcome.attempts.isNotEmpty())
        assertTrue(outcome.attempts.first().message.contains("strictly isolated", ignoreCase = true))
    }

    @Test
    fun realHttpClientFetchModelsTestConnectionAndInferenceAcrossGeminiAndCustomProvider() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val receivedGeminiHeader = mutableListOf<String>()
        val receivedCustomHeaders = mutableListOf<String>()
        try {
            server.createContext("/v1beta/models") { ex ->
                receivedGeminiHeader.add(ex.requestHeaders.getFirst("x-goog-api-key").orEmpty())
                val path = ex.requestURI.path
                val body = if (path.endsWith(":generateContent")) {
                    """{"candidates":[{"content":{"parts":[{"text":"READY_GEMINI_CODER"}]}}]}"""
                } else {
                    """{"models":[{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-2.5-pro","supportedGenerationMethods":["generateContent"]}]}"""
                }
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            server.createContext("/custom/v1/models") { ex ->
                receivedCustomHeaders.add(ex.requestHeaders.getFirst("X-Studio-Auth").orEmpty())
                val body = """{"data":[{"id":"qwen-coder-custom"},{"id":"llama-custom"}]}"""
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            server.createContext("/custom/v1/chat/completions") { ex ->
                receivedCustomHeaders.add(ex.requestHeaders.getFirst("X-Org-Id").orEmpty())
                val body = """{"choices":[{"message":{"content":"READY_CUSTOM_ENDPOINT"}}]}"""
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            server.start()

            val port = server.address.port
            val client = BuildStudioProviderClient()

            // Test Gemini coding slot
            val geminiSlot = ProviderSlotConfig.defaultFor(BuildTargetType.WEBSITE, BuildProviderType.GEMINI)
                .copy(baseUrl = "http://127.0.0.1:$port/v1beta", modelId = "gemini-2.5-flash")
            val fetchGemini = client.fetchModels(geminiSlot, "coding-gemini-secret-123", "")
            assertTrue(fetchGemini.success)
            assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"), fetchGemini.models)

            val inferGemini = client.runInference(geminiSlot, "coding-gemini-secret-123", "", "Say ready")
            assertTrue(inferGemini.success)
            assertEquals("READY_GEMINI_CODER", inferGemini.text)
            assertTrue(receivedGeminiHeader.all { it == "coding-gemini-secret-123" })

            // Test Custom Provider slot
            val customSlot = ProviderSlotConfig.defaultFor(BuildTargetType.ANDROID, BuildProviderType.CUSTOM).copy(
                baseUrl = "http://127.0.0.1:$port/custom/v1",
                modelId = "qwen-coder-custom",
                enabled = true,
                customAuthType = CustomAuthType.CUSTOM_HEADER,
                customAuthHeaderName = "X-Studio-Auth"
            )
            val connCustom = client.testConnection(customSlot, "custom-secret-999", "X-Org-Id: venom-lab")
            assertTrue(connCustom.success)
            val inferCustom = client.runInference(customSlot, "custom-secret-999", "X-Org-Id: venom-lab", "Generate code")
            assertTrue(inferCustom.success)
            assertEquals("READY_CUSTOM_ENDPOINT", inferCustom.text)
            assertTrue("custom-secret-999" in receivedCustomHeaders)
            assertTrue("venom-lab" in receivedCustomHeaders)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun fallbackRetriesTemporaryErrorsFollowsPriorityConfirmsSwitchAndSupportsProjectOverride() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val geminiCalls = AtomicInteger(0)
        var geminiFailMode = "TEMP_ONCE"
        try {
            server.createContext("/gemini/models") { ex ->
                val count = geminiCalls.incrementAndGet()
                val shouldFail = when (geminiFailMode) {
                    "TEMP_ONCE" -> count == 1
                    "TEMP_ALWAYS" -> true
                    else -> false
                }
                val (code, body) = if (shouldFail) {
                    503 to """{"error":{"message":"Temporary upstream overload"}}"""
                } else {
                    200 to """{"candidates":[{"content":{"parts":[{"text":"FROM_GEMINI_RETRY"}]}}]}"""
                }
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(code, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            server.createContext("/groq/chat/completions") { ex ->
                val body = """{"choices":[{"message":{"content":"FROM_GROQ_FALLBACK"}}]}"""
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            server.createContext("/openrouter/chat/completions") { ex ->
                val body = """{"choices":[{"message":{"content":"FROM_OPENROUTER"}}]}"""
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            server.start()
            val port = server.address.port

            val vault = InMemorySecretVault().apply {
                saveProviderApiKey(BuildTargetType.WEBSITE, BuildProviderType.GEMINI, "gem-key-111111")
                saveProviderApiKey(BuildTargetType.WEBSITE, BuildProviderType.GROQ, "gsk_key-222222")
                saveProviderApiKey(BuildTargetType.WEBSITE, BuildProviderType.OPENROUTER, "or-key-333333")
            }

            var config = BuildStudioAiConfigStorage()
                .withUpdatedSlot(
                    ProviderSlotConfig.defaultFor(BuildTargetType.WEBSITE, BuildProviderType.GEMINI)
                        .copy(baseUrl = "http://127.0.0.1:$port/gemini", modelId = "gemini-2.5-flash")
                )
                .withUpdatedSlot(
                    ProviderSlotConfig.defaultFor(BuildTargetType.WEBSITE, BuildProviderType.GROQ)
                        .copy(baseUrl = "http://127.0.0.1:$port/groq", modelId = "llama-3.3-70b-versatile")
                )
                .withUpdatedSlot(
                    ProviderSlotConfig.defaultFor(BuildTargetType.WEBSITE, BuildProviderType.OPENROUTER)
                        .copy(baseUrl = "http://127.0.0.1:$port/openrouter", modelId = "openai/gpt-4o-mini")
                )
                .withUpdatedSettings(
                    BuildTargetType.WEBSITE,
                    BuildStudioAiConfigStorage().settingsFor(BuildTargetType.WEBSITE).copy(
                        primaryProvider = BuildProviderType.GEMINI,
                        automaticFallbackEnabled = true,
                        retryBeforeFallback = true,
                        maxSameProviderRetries = 1,
                        priorityOrder = listOf(
                            BuildProviderType.GEMINI,
                            BuildProviderType.GROQ,
                            BuildProviderType.OPENROUTER,
                            BuildProviderType.NVIDIA,
                            BuildProviderType.CUSTOM
                        ),
                        projectProviderOverrides = mapOf("proj_shop" to BuildProviderType.OPENROUTER)
                    )
                )

            val executor = BuildStudioFallbackExecutor(BuildStudioProviderClient(), vault, retryDelayMs = 0L)

            // 1. Temporary failure recovers on same-provider retry without switching provider
            val retrySuccess = executor.executeInference(config, BuildTargetType.WEBSITE, "hi")
            assertTrue(retrySuccess.success)
            assertEquals(BuildProviderType.GEMINI, retrySuccess.finalProvider)
            assertFalse(retrySuccess.wasFallbackUsed)
            assertEquals(1, retrySuccess.totalRetries)
            assertEquals(2, retrySuccess.attempts.size)

            // 2. Persistent temporary error retries once then falls back by priority to GROQ
            geminiFailMode = "TEMP_ALWAYS"
            val fallbackSuccess = executor.executeInference(config, BuildTargetType.WEBSITE, "hi")
            assertTrue(fallbackSuccess.success)
            assertEquals(BuildProviderType.GROQ, fallbackSuccess.finalProvider)
            assertTrue(fallbackSuccess.wasFallbackUsed)
            assertEquals("FROM_GROQ_FALLBACK", fallbackSuccess.responseText)

            // 3. Automatic fallback OFF refuses to switch
            val noFallbackCfg = config.withUpdatedSettings(
                BuildTargetType.WEBSITE,
                config.settingsFor(BuildTargetType.WEBSITE).copy(automaticFallbackEnabled = false)
            )
            val stopped = executor.executeInference(noFallbackCfg, BuildTargetType.WEBSITE, "hi")
            assertFalse(stopped.success)
            assertEquals(BuildProviderType.GEMINI, stopped.finalProvider)

            // 4. Confirm before fallback switch: decline cancels cleanly; approve switches
            val confirmCfg = config.withUpdatedSettings(
                BuildTargetType.WEBSITE,
                config.settingsFor(BuildTargetType.WEBSITE).copy(confirmBeforeFallbackSwitch = true)
            )
            val declined = executor.executeInference(
                config = confirmCfg,
                target = BuildTargetType.WEBSITE,
                prompt = "hi",
                onConfirmFallbackSwitch = { false }
            )
            assertFalse(declined.success)
            assertTrue(declined.wasCancelledByUser)

            var promptedSwitch = false
            val approved = executor.executeInference(
                config = confirmCfg,
                target = BuildTargetType.WEBSITE,
                prompt = "hi",
                onConfirmFallbackSwitch = { prompt ->
                    promptedSwitch = prompt.fromProvider == BuildProviderType.GEMINI &&
                        prompt.toProvider == BuildProviderType.GROQ
                    true
                }
            )
            assertTrue(promptedSwitch)
            assertTrue(approved.success)
            assertEquals(BuildProviderType.GROQ, approved.finalProvider)

            // 5. Per-project override selects OPENROUTER for "proj_shop"
            val projectRun = executor.executeInference(
                config = config,
                target = BuildTargetType.WEBSITE,
                prompt = "hi",
                projectId = "proj_shop"
            )
            assertTrue(projectRun.success)
            assertEquals(BuildProviderType.OPENROUTER, projectRun.finalProvider)
            assertEquals("FROM_OPENROUTER", projectRun.responseText)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun logValidatorRedactsBuildStudioProviderSecrets() {
        val validator = AIResponseValidator()
        val msg = validator.sanitizeLogMessage(
            raw = "Provider call failed with key=AIzaSy1234567890abcd token=gsk_superSecretToken99 custom=my-custom-secret-key",
            apiKey = "AIzaSyLiveVoiceKey999",
            extraSecrets = listOf("my-custom-secret-key")
        )
        assertFalse(msg.contains("AIzaSy1234567890abcd"))
        assertFalse(msg.contains("gsk_superSecretToken99"))
        assertFalse(msg.contains("my-custom-secret-key"))
        assertTrue(msg.contains("[REDACTED"))
    }
}
