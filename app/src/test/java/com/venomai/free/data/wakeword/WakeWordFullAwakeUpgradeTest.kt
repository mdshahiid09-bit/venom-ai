package com.venomai.free.data.wakeword

import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayActionCallbacks
import com.venomai.free.overlay.data.OverlayRenderParams
import com.venomai.free.overlay.data.StyleCustomization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordFullAwakeUpgradeTest {

    @Test
    fun sleepPhrasesMatchHindiHinglishAndEnglishVariants() {
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("so jao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("abhi so jao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("chup ho jao"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("venom sleep"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("go to sleep"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("standby"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("अभी सो जाओ"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("चुप हो जाओ"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("वेनम सो जाओ"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("aaj weather kaisa hai"))
    }

    @Test
    fun naturalSleepGoodbyeMatchesVoiceGenderAndLanguage() {
        assertEquals(
            "ठीक है, मैं सो जाती हूँ।",
            WakeWordMatcher.buildNaturalSleepGoodbye(isFemaleVoice = true, isEnglishMode = false)
        )
        assertEquals(
            "ठीक है, मैं सो जाता हूँ।",
            WakeWordMatcher.buildNaturalSleepGoodbye(isFemaleVoice = false, isEnglishMode = false)
        )
        assertEquals(
            "Okay, going to sleep.",
            WakeWordMatcher.buildNaturalSleepGoodbye(isFemaleVoice = true, isEnglishMode = true)
        )
    }

    @Test
    fun overlayRenderParamsSupportPausedStandbyAndMinimizeCallbacks() {
        var minimized = false
        var resumed = false
        val params = OverlayRenderParams(
            state = OverlayState.Idle,
            config = StyleCustomization(),
            voiceLevelProvider = { 0.2f },
            isKeyboardMode = false,
            isContinuousVoiceMode = true,
            isDemoMode = false,
            isSessionPaused = true,
            callbacks = OverlayActionCallbacks(
                onMinimize = { minimized = true },
                onResumeSession = { resumed = true }
            )
        )
        assertTrue(params.isSessionPaused)
        params.callbacks.onMinimize()
        params.callbacks.onResumeSession()
        assertTrue(minimized)
        assertTrue(resumed)
    }

    @Test
    fun screenVisionStopNeverTriggersVoiceCloseOrSleep() {
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("screen dekhna band karo"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("screen vision band karo"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("stop screen vision"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("स्क्रीन देखना बंद करो"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("flashlight band karo"))
        assertFalse(WakeWordMatcher.isVoiceCloseCommand("wifi band kar do"))
        assertTrue(WakeWordMatcher.isVoiceCloseCommand("band karo"))
        assertEquals(
            com.venomai.free.data.tools.ScreenVisionVoiceAction.STOP_WATCHING,
            com.venomai.free.data.tools.ScreenVisionPolicyHelper.resolveAction("sleep", "screen dekhna band karo")
        )
        assertEquals(
            com.venomai.free.data.tools.ScreenVisionVoiceAction.STOP_WATCHING,
            com.venomai.free.data.tools.ScreenVisionPolicyHelper.resolveAction("stop_watching", "stop screen vision")
        )
        assertEquals(
            com.venomai.free.data.tools.ScreenVisionVoiceAction.SLEEP,
            com.venomai.free.data.tools.ScreenVisionPolicyHelper.resolveAction("sleep", "so jao")
        )
    }
}
