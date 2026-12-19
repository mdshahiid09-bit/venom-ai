package com.venomai.free.ui.onboarding.cinematic

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.venomai.free.audio.CinematicPersona
import com.venomai.free.audio.CinematicVoiceDirector

/**
 * Drop-in first-launch gate for CinematicOnboardingScreen.
 * Shows once on fresh install, persists completion & chosen persona,
 * and falls straight through to [content] afterwards.
 */
@Composable
fun CinematicOnboardingHost(
    forceShow: Boolean = false,
    onVerifyGeminiKey: (String, (Boolean, String?) -> Unit) -> Unit = { key, cb ->
        cb(
            key.trim().length >= 20,
            if (key.trim().length < 20) "Valid Gemini API key enter karo." else null
        )
    },
    onPersonaSelected: (CinematicPersona) -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var showOnboarding by remember(forceShow) {
        mutableStateOf(forceShow || !CinematicVoiceDirector.isOnboardingCompleted(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { /* User can proceed whether granted or not; voice director handles gracefully */ }

    if (showOnboarding) {
        CinematicOnboardingScreen(
            onRequestPermissions = {
                val perms = buildList {
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }.toTypedArray()
                permissionLauncher.launch(perms)
            },
            onVerifyGeminiKey = onVerifyGeminiKey,
            onFinished = { persona ->
                CinematicVoiceDirector.markOnboardingCompleted(context, persona)
                onPersonaSelected(persona)
                showOnboarding = false
            }
        )
    } else {
        content()
    }
}
