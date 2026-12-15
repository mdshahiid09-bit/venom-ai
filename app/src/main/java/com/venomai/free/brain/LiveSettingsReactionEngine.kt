package com.venomai.free.brain

import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.data.model.VenomSettings

/**
 * Detects live setting & feature changes in real time and formats crisp directives
 * so Venom AI immediately understands every tap/toggle and reacts naturally in its active voice.
 */
object LiveSettingsReactionEngine {

    fun describeSettingsChanges(old: VenomSettings, updated: VenomSettings): List<String> {
        val changes = mutableListOf<String>()
        if (old.voiceName != updated.voiceName) {
            changes += "Voice switched from '${old.voiceName}' to '${updated.voiceName}'"
        }
        if (old.girlfriendVoiceName != updated.girlfriendVoiceName) {
            changes += "Girlfriend voice switched to '${updated.girlfriendVoiceName}'"
        }
        if (old.modelId != updated.modelId) {
            changes += "AI Live model switched from '${old.modelId}' to '${updated.modelId}'"
        }
        if (old.languageCode != updated.languageCode || old.preferredLanguageId != updated.preferredLanguageId) {
            changes += "Language changed to '${updated.preferredLanguageId}' (${updated.languageCode})"
        }
        if (old.voicePersonality != updated.voicePersonality) {
            changes += "Personality switched to '${updated.voicePersonality}'"
        }
        if (old.orbStyleId != updated.orbStyleId) {
            val orbName = OrbStyle.fromId(updated.orbStyleId).displayName
            changes += "Live Orb design switched to '$orbName'"
        }
        if (old.uiDesignThemeId != updated.uiDesignThemeId) {
            val themeName = UiDesignTheme.fromId(updated.uiDesignThemeId).displayName
            changes += "App UI Design Theme switched to '$themeName'"
        }
        if (old.bargeInEnabled != updated.bargeInEnabled) {
            changes += "Barge-In (voice interrupt) turned ${if (updated.bargeInEnabled) "ON" else "OFF"}"
        }
        if (old.bargeInSensitivity != updated.bargeInSensitivity) {
            changes += "Barge-In sensitivity set to '${updated.bargeInSensitivity.name}'"
        }
        if (old.loudspeakerEnabled != updated.loudspeakerEnabled) {
            changes += "Loudspeaker mode turned ${if (updated.loudspeakerEnabled) "ON" else "OFF"}"
        }
        if (old.micGainBoostEnabled != updated.micGainBoostEnabled) {
            changes += "Mic Gain Boost turned ${if (updated.micGainBoostEnabled) "ON" else "OFF"}"
        }
        if (old.highSpeechSensitivity != updated.highSpeechSensitivity) {
            changes += "High Speech Sensitivity turned ${if (updated.highSpeechSensitivity) "ON" else "OFF"}"
        }
        if (old.wakeWordEnabled != updated.wakeWordEnabled) {
            changes += "Hey Venom Wake Word turned ${if (updated.wakeWordEnabled) "ON" else "OFF"}"
        }
        if (old.memoryPaused != updated.memoryPaused) {
            changes += "AI Memory ${if (updated.memoryPaused) "PAUSED" else "RESUMED"}"
        }
        if (old.venomGender != updated.venomGender) {
            changes += "Venom gender persona switched to '${updated.venomGender}'"
        }
        return changes
    }

    fun buildInstantReactionPrompt(changeSummary: String): String {
        val clean = changeSummary.trim()
        return "[LIVE SETTING/FEATURE UPDATED BY USER RIGHT NOW]: $clean. " +
            "You just felt this change happen live inside your own app! " +
            "Immediately react in 1 short, natural, conversational spoken sentence in your current active voice/persona acknowledging the exact change."
    }
}
