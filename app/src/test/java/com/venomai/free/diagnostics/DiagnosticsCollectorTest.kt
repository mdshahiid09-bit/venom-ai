package com.venomai.free.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsCollectorTest {

    @Test
    fun redactSensitiveText_stripsApiKeysQueryParamsAndBearerTokens() {
        val raw = "Error calling ?key=AIzaSyDUMMYTESTKEY1234567890abcd with Bearer secretToken123"
        val clean = DiagnosticsMath.redactSensitiveText(raw)
        assertFalse(clean.contains("AIzaSy"))
        assertFalse(clean.contains("secretToken123"))
        assertTrue(clean.contains("[REDACTED]"))
    }

    @Test
    fun computeHealthScore_ignoresOffItemsAndReflectsIssues() {
        val allGood = listOf(
            DiagnosticCheckItem("a", "A", "ok", "d", HealthStatus.HEALTHY),
            DiagnosticCheckItem("b", "B", "off", "d", HealthStatus.OFF)
        )
        assertEquals(100, DiagnosticsMath.computeHealthScore(allGood))

        val mixed = listOf(
            DiagnosticCheckItem("a", "A", "ok", "d", HealthStatus.HEALTHY),
            DiagnosticCheckItem("b", "B", "warn", "d", HealthStatus.WARN)
        )
        assertEquals(80, DiagnosticsMath.computeHealthScore(mixed))

        assertEquals(100, DiagnosticsMath.computeHealthScore(emptyList()))
    }

    @Test
    fun buildRedactedReport_containsMetadataAndNeverLeaksKeys() {
        val checks = listOf(
            DiagnosticCheckItem("k", "Gemini API", "Configured", "url?key=AIzaSySECRETKEY9999999999999", HealthStatus.HEALTHY)
        )
        val report = DiagnosticsMath.buildRedactedReport(
            appVersion = "1.0.337",
            versionCode = 338,
            androidRelease = "15",
            sdkInt = 35,
            deviceModel = "TestDevice",
            batteryPercent = 82,
            isCharging = false,
            batteryTempC = 34.5f,
            availableMemoryMb = 2048L,
            totalMemoryMb = 6144L,
            availableStorageMb = 12000L,
            healthScorePercent = 100,
            checks = checks
        )
        assertTrue(report.contains("v1.0.337 (code 338)"))
        assertTrue(report.contains("Health Score: 100%"))
        assertFalse(report.contains("AIzaSySECRETKEY"))
    }
}
