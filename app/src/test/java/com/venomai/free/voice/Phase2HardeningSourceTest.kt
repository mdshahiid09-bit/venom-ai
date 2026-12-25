package com.venomai.free.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Phase2HardeningSourceTest {
    private fun repoFile(rel: String): String {
        val candidates = listOf(File(rel), File("../$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $rel from ${File(".").absolutePath}")
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun voskWakeWordEngine_guardsOfflineRecognizerAndDefersShutdown() {
        val src = repoFile("app/src/main/java/com/venomai/free/data/wakeword/VoskWakeWordEngine.kt")
        assertTrue(src.contains("private var offlineJobRunning: Boolean = false"))
        assertTrue(src.contains("private var pendingModelShutdown: Boolean = false"))
        assertTrue(src.contains("activeRecognizer = recognizer"))
        assertTrue(src.contains("if (offlineJobRunning)"))
        assertTrue(src.contains("if (pendingModelShutdown)"))
    }

    @Test
    fun liveAudioEngine_usesTimedPollAndNonBlockingWrites() {
        val src = repoFile("app/src/main/java/com/venomai/free/data/live/LiveAudioEngine.kt")
        assertFalse("Blocking playbackQueue.take() must be removed", src.contains("playbackQueue.take()"))
        assertTrue(src.contains("playbackQueue.poll(PLAYBACK_POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS)"))
        assertFalse("Blocking AudioTrack.WRITE_BLOCKING must be replaced", src.contains("AudioTrack.WRITE_BLOCKING"))
        assertTrue(src.contains("AudioTrack.WRITE_NON_BLOCKING"))
    }

    @Test
    fun mainActivity_unregistersFaceUnlockReceiverOnDestroy() {
        val src = repoFile("app/src/main/java/com/venomai/free/MainActivity.kt")
        val onDestroyStart = src.indexOf("override fun onDestroy()")
        assertTrue(onDestroyStart >= 0)
        val onDestroySnippet = src.substring(onDestroyStart, (onDestroyStart + 400).coerceAtMost(src.length))
        assertTrue(onDestroySnippet.contains("unregisterReceiver(receiver)"))
        assertTrue(onDestroySnippet.contains("faceUnlockReceiver = null"))
    }

    @Test
    fun venomViewModel_initializesAuthAfterStateLoadAndReleasesStopSpotter() {
        val src = repoFile("app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt")
        val initStart = src.indexOf("    init {")
        assertTrue(initStart >= 0)
        val initSlice = src.substring(initStart)
        val gateIdx = initSlice.indexOf("syncAudioEngineOwnerGate()")
        val authIdx = initSlice.indexOf("initializeGoogleAuthSession()")
        assertTrue("syncAudioEngineOwnerGate() must precede initializeGoogleAuthSession()", gateIdx in 1 until authIdx)
        assertTrue(src.contains("if (voskStopSpotter.isInitialized()) voskStopSpotter.value.release()"))
    }

    @Test
    fun voskStopCommandSpotter_guardsAsyncInitWithIsReleased() {
        val src = repoFile("app/src/main/java/com/venomai/free/data/live/VoskStopCommandSpotter.kt")
        assertTrue(src.contains("private var isReleased = false"))
        assertTrue(src.contains("isReleased = true"))
        assertTrue(src.contains("if (isReleased) return@synchronized"))
    }
}
