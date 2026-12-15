package com.venomai.free.security

import com.venomai.free.data.remote.RemotePlanCatalogItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseKeyCryptoVaultTest {

    @Test
    fun licenseKeyMaskingHidesMiddleSegment() {
        assertEquals(
            "VNM-PRO-••••-2222",
            LicenseKeyCryptoVault.maskLicenseKey("  vnm-pro-1111-2222  ")
        )
    }

    @Test
    fun sha256HashingIsDeterministicAcrossCaseAndSpaces() {
        val h1 = LicenseKeyCryptoVault.hashLicenseKeySha256("vnm-max-9999-8888")
        val h2 = LicenseKeyCryptoVault.hashLicenseKeySha256("  VNM-MAX-9999-8888 ")
        assertEquals(64, h1.length)
        assertEquals(h1, h2)
    }

    @Test
    fun hmacDetectsPlanTierOrExpiryTampering() {
        val key = "VNM-PRO-1111-2222"
        val dev = "hw_fingerprint_abc123"
        val exp = 1_800_000_000_000L
        val sig = LicenseKeyCryptoVault.computeIntegrityHmac(key, "PRO", exp, dev)

        assertTrue(LicenseKeyCryptoVault.verifyIntegrityHmac(key, "PRO", exp, dev, sig))
        assertFalse(LicenseKeyCryptoVault.verifyIntegrityHmac(key, "MAX", exp, dev, sig))
        assertFalse(LicenseKeyCryptoVault.verifyIntegrityHmac(key, "PRO", exp + 86_400_000L, dev, sig))
        assertFalse(LicenseKeyCryptoVault.verifyIntegrityHmac(key, "PRO", exp, "other_device", sig))
    }

    @Test
    fun pureInrFormattingHasZeroUsdOrDollarSigns() {
        val pro = RemotePlanCatalogItem(id = "PRO", name = "Pro", priceInr = 99.0, discountPercent = 0, billingCycle = "30 Days")
        val max = RemotePlanCatalogItem(id = "MAX", name = "Max", priceInr = 500.0, discountPercent = 20, billingCycle = "365 Days")
        val proStr = pro.formatInrSummary()
        val maxStr = max.formatInrSummary()

        assertTrue(proStr.contains("₹99"))
        assertFalse(proStr.contains("$"))
        assertFalse(proStr.contains("USD", ignoreCase = true))

        assertTrue(maxStr.contains("₹400"))
        assertTrue(maxStr.contains("20% OFF"))
        assertFalse(maxStr.contains("$"))
        assertFalse(maxStr.contains("USD", ignoreCase = true))
    }
}
