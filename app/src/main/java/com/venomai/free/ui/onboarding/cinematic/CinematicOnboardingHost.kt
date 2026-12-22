package com.venomai.free.ui.onboarding.cinematic

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.venomai.free.audio.CinematicPersona
import com.venomai.free.audio.CinematicVoiceDirector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Production first-launch & Menu replay gate wired to Venom AI's real API key & voice settings.
 * Performs live HTTPS ping verification against Google Gemini API (zero fake validation).
 */
@Composable
fun CinematicOnboardingHost(
    forceShow: Boolean = false,
    initialApiKey: String = "",
    onSaveApiKey: (String) -> Unit = {},
    onPersonaSelected: (CinematicPersona) -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val replayRequested by CinematicReplayController.replayRequested.collectAsState()
    var firstLaunchPending by remember {
        mutableStateOf(!CinematicVoiceDirector.isOnboardingCompleted(context))
    }

    val showOnboarding = forceShow || firstLaunchPending || replayRequested

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Screen auto-refreshes live Granted/Pending badges via ON_RESUME */ }

    if (showOnboarding) {
        CinematicOnboardingScreen(
            initialApiKey = initialApiKey,
            initialPersona = CinematicVoiceDirector.getSavedPersona(context),
            onRequestPermissions = {
                val perms = buildList {
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }.toTypedArray()
                permissionLauncher.launch(perms)
            },
            onVerifyGeminiKey = { rawKey, cb ->
                scope.launch {
                    val result = verifyGeminiApiKeyLive(rawKey)
                    cb(result.first, result.second)
                }
            },
            onFinished = { persona, verifiedKey ->
                CinematicVoiceDirector.markOnboardingCompleted(context, persona)
                if (verifiedKey.isNotBlank()) {
                    onSaveApiKey(verifiedKey)
                }
                onPersonaSelected(persona)
                firstLaunchPending = false
                CinematicReplayController.dismissReplay()
            }
        )
    } else {
        content()
    }
}

private suspend fun verifyGeminiApiKeyLive(rawKey: String): Pair<Boolean, String?> =
    withContext(Dispatchers.IO) {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) return@withContext false to "API key cannot be empty."
        if (cleaned.startsWith("VNM-", ignoreCase = true)) {
            return@withContext false to "That is a Venom License Key. Please enter your Gemini API Key (AIza...)."
        }
        var conn: HttpURLConnection? = null
        try {
            val encoded = URLEncoder.encode(cleaned, "UTF-8")
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$encoded")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                useCaches = false
            }
            val code = conn.responseCode
            when (code) {
                in 200..299 -> true to null
                400, 403 -> false to "Invalid or restricted Gemini API key (HTTP $code)."
                429 -> true to null // Key is valid, just rate-limited right now
                else -> false to "Google API returned HTTP $code. Please try again."
            }
        } catch (e: Exception) {
            false to "Network error: ${e.message ?: "Please check your internet connection."}"
        } finally {
            conn?.disconnect()
        }
    }
