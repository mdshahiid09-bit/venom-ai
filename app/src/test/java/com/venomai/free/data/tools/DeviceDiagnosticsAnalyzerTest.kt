package com.venomai.free.data.tools

import com.venomai.free.automation.ThermalSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeviceDiagnosticsAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun formatBytesHuman_scalesUnitsCleanly() {
        assertEquals("512 B", DeviceDiagnosticsAnalyzer.formatBytesHuman(512L))
        assertEquals("4 KB", DeviceDiagnosticsAnalyzer.formatBytesHuman(4L * 1024L))
        assertEquals("2.5 MB", DeviceDiagnosticsAnalyzer.formatBytesHuman((2.5 * 1024 * 1024).toLong()))
        assertEquals("1.50 GB", DeviceDiagnosticsAnalyzer.formatBytesHuman((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun scanDirectoryBounded_sumsBytesAndRespectsFileCap() {
        val root = tempFolder.newFolder("scan")
        val sub = File(root, "sub").apply { mkdirs() }
        File(root, "a.bin").writeBytes(ByteArray(1200))
        File(sub, "b.bin").writeBytes(ByteArray(800))

        val (bytes, count, truncated) = DeviceDiagnosticsAnalyzer.scanDirectoryBounded(
            dir = root,
            maxDepth = 3,
            maxFiles = 10,
            deadlineMs = Long.MAX_VALUE,
            largeSink = null,
            parentLabel = "Test"
        )
        assertEquals(2000L, bytes)
        assertEquals(2, count)
        assertFalse(truncated)

        val (_, cappedCount, wasTruncated) = DeviceDiagnosticsAnalyzer.scanDirectoryBounded(
            dir = root,
            maxDepth = 3,
            maxFiles = 1,
            deadlineMs = Long.MAX_VALUE,
            largeSink = null,
            parentLabel = "Test"
        )
        assertEquals(1, cappedCount)
        assertTrue(wasTruncated)
    }

    @Test
    fun formatStorageReportText_reportsScopedStorageHonestyAndCategories() {
        val restricted = StorageAnalysisReport(
            totalBytes = 100L * 1024 * 1024 * 1024,
            usedBytes = 80L * 1024 * 1024 * 1024,
            freeBytes = 20L * 1024 * 1024 * 1024,
            usedPct = 80,
            freePct = 20,
            lowStorage = false,
            allFilesAccessGranted = false,
            categories = emptyList(),
            largestFiles = emptyList(),
            venomAppBytes = 64L * 1024 * 1024,
            venomCacheBytes = 12L * 1024 * 1024,
            scannedFiles = 15,
            truncated = false,
            recommendations = DeviceDiagnosticsAnalyzer.buildStorageRecommendations(
                freePct = 20,
                freeBytes = 20L * 1024 * 1024 * 1024,
                categories = emptyList(),
                venomCacheBytes = 12L * 1024 * 1024,
                allFilesAccessGranted = false
            )
        )
        val txtRestricted = DeviceDiagnosticsAnalyzer.formatStorageReportText(restricted)
        assertTrue(txtRestricted.contains("All Files Access not granted"))
        assertTrue(txtRestricted.contains("80% used"))

        val full = restricted.copy(
            allFilesAccessGranted = true,
            lowStorage = true,
            categories = listOf(StorageCategorySize("Videos", 12L * 1024 * 1024 * 1024, 42)),
            largestFiles = listOf(LargeFileItem("clip.mp4", "Videos", 2L * 1024 * 1024 * 1024))
        )
        val txtFull = DeviceDiagnosticsAnalyzer.formatStorageReportText(full)
        assertTrue(txtFull.contains("LOW STORAGE WARNING"))
        assertTrue(txtFull.contains("Videos: 12.00 GB (42 files)"))
        assertTrue(txtFull.contains("clip.mp4"))
    }

    @Test
    fun formatThermalAnalysisText_includesHeadroomSeverityVoltageAndRam() {
        val text = DeviceDiagnosticsAnalyzer.formatThermalAnalysisText(
            tempC = 41.5f,
            isCharging = true,
            chargingSource = "Charging (AC Wall)",
            batteryPct = 62,
            healthLabel = "Good",
            voltageV = 4.12f,
            osThermalLabel = "Moderate",
            headroom = 0.87f,
            severity = ThermalSeverity.HOT,
            ramUsedPct = 74,
            ramLowMemory = false,
            coolDownActive = false,
            actionSummary = null,
            tips = "Unplug charger"
        )
        assertTrue(text.contains("41.5°C"))
        assertTrue(text.contains("Severity: HOT"))
        assertTrue(text.contains("Thermal Headroom (10s): 0.87"))
        assertTrue(text.contains("Charging (AC Wall)"))
        assertTrue(text.contains("4.12V"))
        assertTrue(text.contains("RAM Load: 74%"))
    }
}
