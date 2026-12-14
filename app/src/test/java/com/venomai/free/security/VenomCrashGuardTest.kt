package com.venomai.free.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VenomCrashGuardTest {

    @Test
    fun writeCrashReportCreatesRedactedLastCrashFile() {
        val tempDir: File = Files.createTempDirectory("venom_crash_guard_test").toFile()
        try {
            val fakeKey = "AIzaSyD-1234567890ABCDEFGHIJKLMNOPQRS"
            val ex = IllegalStateException("Keystore AEAD failed for token=$fakeKey Bearer secretTok123")

            val outFile = VenomCrashGuard.writeCrashReport(
                filesDir = tempDir,
                threadName = "main",
                throwable = ex,
                timestampMs = 1_700_000_000_000L
            )

            assertTrue(outFile.exists())
            assertTrue(outFile.name == VenomCrashGuard.CRASH_FILE_NAME)
            val content = outFile.readText(Charsets.UTF_8)
            assertTrue(content.contains("IllegalStateException"))
            assertTrue(content.contains("Thread: main"))
            assertTrue(content.contains("[REDACTED_GOOGLE_KEY]"))
            assertTrue(content.contains("Bearer [REDACTED]"))
            assertFalse(content.contains(fakeKey))
            assertFalse(content.contains("secretTok123"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
