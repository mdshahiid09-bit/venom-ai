package com.venomai.free.data.wakeword

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordForegroundServiceTest {

    @Test
    fun wakeWordServiceBus_updatesSnapshotCleanly() {
        WakeWordServiceBus.update {
            it.copy(
                isServiceRunning = true,
                listeningStatus = WakeWordListeningStatus.LISTENING,
                lastDetectedPhrase = "hey venom",
                lastWakeAtMs = 123456L,
                lastError = ""
            )
        }
        val snap = WakeWordServiceBus.state.value
        assertTrue(snap.isServiceRunning)
        assertEquals(WakeWordListeningStatus.LISTENING, snap.listeningStatus)
        assertEquals("hey venom", snap.lastDetectedPhrase)
        assertEquals(123456L, snap.lastWakeAtMs)

        WakeWordServiceBus.update {
            WakeWordServiceSnapshot()
        }
        assertFalse(WakeWordServiceBus.state.value.isServiceRunning)
    }

    @Test
    fun wakeWordForegroundService_actionAndExtraConstantsAreDistinct() {
        val actions = setOf(
            WakeWordForegroundService.ACTION_START_WAKE_WORD,
            WakeWordForegroundService.ACTION_PAUSE_FOR_LIVE,
            WakeWordForegroundService.ACTION_RESUME_LISTENING,
            WakeWordForegroundService.ACTION_STOP_WAKE_WORD,
            WakeWordForegroundService.ACTION_NOTIF_STOP,
            WakeWordForegroundService.ACTION_SUPPRESS_RETRIGGER,
            WakeWordForegroundService.ACTION_RESTART_WAKE_WORD
        )
        assertEquals(7, actions.size)
        assertEquals("venom_wake_word_triggered", WakeWordForegroundService.EXTRA_WAKE_WORD_TRIGGERED)
        assertEquals("venom_wake_phrase", WakeWordForegroundService.EXTRA_WAKE_PHRASE)
    }
}
