package com.venomai.free.security

import com.venomai.free.data.model.VoiceCatalog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Automated CI Gradle Gate for Venom Ai's MAX-STRICT Zero-Tamper Lock System.
 * Runs automatically inside "Venom Ai Android Build & Release" (testDebugUnitTest)
 * so no tampered APK can ever be built.
 */
class LockedManifestIntegrityTest {

    private fun resolveRepoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        val candidates = listOf(cwd, cwd.parentFile, cwd.parentFile?.parentFile)
        return candidates.firstOrNull { it != null && File(it, "LOCKED_MANIFEST.json").isFile }
            ?: error("LOCKED_MANIFEST.json not found from user.dir=${cwd.absolutePath}")
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun lockedManifest_hasAllRequiredZonesAndExactSha256Matches() {
        val root = resolveRepoRoot()
        val manifestFile = File(root, "LOCKED_MANIFEST.json")
        assertTrue("LOCKED_MANIFEST.json must exist", manifestFile.isFile)

        val parsed = Json.parseToJsonElement(manifestFile.readText(Charsets.UTF_8)).jsonObject
        val zones = parsed["zones"]?.jsonObject
        assertNotNull("zones object missing in LOCKED_MANIFEST.json", zones)

        val requiredZones = listOf(
            "firebase_rtdb",
            "security_and_licensing",
            "voice_and_hinglish_lock",
            "exact_location",
            "jarvis_hud_v5",
            "deep_phone_scan",
            "accessibility_control",
            "wakeword_engine",
            "device_tools_core"
        )
        for (z in requiredZones) {
            assertTrue("Missing required locked zone: $z", zones!!.containsKey(z))
        }

        val mismatches = mutableListOf<String>()
        for ((zoneId, zoneElem) in zones!!) {
            val zObj = zoneElem.jsonObject
            if (zObj["status"]?.jsonPrimitive?.content != "LOCKED") continue
            val filesObj = zObj["files"]?.jsonObject ?: continue
            for ((relPath, metaElem) in filesObj) {
                val expectedSha = metaElem.jsonObject["sha256"]?.jsonPrimitive?.content.orEmpty()
                val target = File(root, relPath)
                if (!target.isFile) {
                    mismatches += "[$zoneId] MISSING: $relPath"
                    continue
                }
                val actualSha = sha256Hex(target)
                if (actualSha != expectedSha) {
                    mismatches += "[$zoneId] SHA-256 MISMATCH: $relPath (expected=${expectedSha.take(12)}, actual=${actualSha.take(12)})"
                }
            }
        }

        assertTrue(
            "Zero-Tamper Lock violation(s):\n${mismatches.joinToString("\n")}",
            mismatches.isEmpty()
        )
    }

    @Test
    fun coreInvariants_rtdbContractAndViewModelLineCapAndFemaleVoiceLockHold() {
        val root = resolveRepoRoot()

        val rtdbFile = File(root, "docs/rtdb_contract.json")
        if (rtdbFile.isFile) {
            val parsedRtdb = Json.parseToJsonElement(rtdbFile.readText(Charsets.UTF_8))
            assertNotNull("docs/rtdb_contract.json must be valid JSON", parsedRtdb)
        }

        val vmFile = File(root, "app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt")
        if (vmFile.isFile) {
            val lineCount = vmFile.readLines(Charsets.UTF_8).size
            assertTrue("VenomViewModel.kt must stay under 4,000 lines (actual=$lineCount)", lineCount < 4000)
        }

        assertEquals("Aoede", VoiceCatalog.DEFAULT_VOICE_ID)
        assertTrue("Male voices must stay permanently removed", VoiceCatalog.maleVoices().isEmpty())
    }
}
