package com.venomai.free

import com.venomai.free.whatsapp.WhatsAppBridgeClient
import com.venomai.free.whatsapp.WhatsAppBridgeHealth
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppBridgeValidationTest {

    private val client = WhatsAppBridgeClient()

    @Test
    fun rejectsBlankFakeAndPlaceholderBridgeInputs() {
        assertNotNull(client.validateBridgeInputs("", ""))
        assertNotNull(client.validateBridgeInputs("demo-url", "1234567890"))
        assertNotNull(client.validateBridgeInputs("https://example.com", "my-real-secret-token"))
        assertNotNull(client.validateBridgeInputs("https://venom-whatsapp-bridge.onrender.com", "short"))
        assertNotNull(client.validateBridgeInputs("https://venom-whatsapp-bridge.onrender.com", "replace-with-a-secret"))
    }

    @Test
    fun acceptsValidRenderHttpsUrlAndRealToken() {
        assertNull(
            client.validateBridgeInputs(
                "https://venom-whatsapp-bridge.onrender.com",
                "vnm_live_9f8a7b6c5d4e3f2a"
            )
        )
    }

    @Test
    fun bridgeHealthRequiresServiceIdentityMongoDbAndAuthVerification() {
        val unverifiedAuth = WhatsAppBridgeHealth(
            ok = true,
            service = WhatsAppBridgeHealth.EXPECTED_SERVICE_NAME,
            dbConnected = true,
            authVerified = false
        )
        assertFalse(unverifiedAuth.isFullyVerified())

        val wrongService = WhatsAppBridgeHealth(
            ok = true,
            service = "other-service",
            dbConnected = true,
            authVerified = true
        )
        assertFalse(wrongService.isFullyVerified())

        val fullyVerified = WhatsAppBridgeHealth(
            ok = true,
            service = WhatsAppBridgeHealth.EXPECTED_SERVICE_NAME,
            dbConnected = true,
            authVerified = true
        )
        assertTrue(fullyVerified.isFullyVerified())
    }
}
