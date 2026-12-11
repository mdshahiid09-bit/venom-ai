# Microphone Coexistence Guard (External App Mic Yield & Auto-Resume)

## Overview
Starting in **v1.0.164 (Build 165)**, Venom AI includes a **Microphone Coexistence Guard** so background wake-word listening (`WakeWordForegroundService`) and active Live Voice sessions (`LiveAudioEngine`) never deadlock or permanently block other apps (such as **Google Gemini**, **WhatsApp Voice Notes / Calls**, **Phone Calls**, **Camera**, or **Voice Recorder**) from using the Android microphone.

## Root Cause of `"Gemini can't start when another app is using the microphone"`
1. **Background Wake-Word `AudioRecord` Hold**: When `"Hey Venom"` background listening is enabled, `WakeWordForegroundService` keeps `VoskWakeWordEngine` (`AudioRecord` with `VOICE_RECOGNITION`) active while the screen is unlocked.
2. **Android 10+ Exclusive / Priority Mic Rules**: When another foreground app requests the microphone, Android either silences the background `AudioRecord` (`AudioRecordingConfiguration.isClientSilenced == true`), enters `MODE_IN_CALL` / `MODE_IN_COMMUNICATION`, or (in the case of Google Gemini) checks `AudioManager.getActiveRecordingConfigurations()` and shows *"Gemini can't start when another app is using the microphone"* if another app is still holding an open `AudioRecord`.
3. **Missing Audio-Focus Loss Yield in `LiveAudioEngine`**: Previously, `LiveAudioEngine` requested `AUDIOFOCUS_GAIN_TRANSIENT` without an `OnAudioFocusChangeListener`, so an incoming phone call or external voice assistant taking audio focus did not automatically release Venom AI's `AudioRecord`.

## Architecture & 3-Layer Fix

### Layer 1: `MicrophoneCoexistencePolicy` (`com.venomai.free.data.wakeword`)
Pure-Kotlin, unit-tested decision engine with zero Android framework dependencies:
- **`shouldYieldWakeWordMic(...)`**: Returns `true` when Venom Live is NOT active and any of the following occur:
  - Android flags our background recording as silenced (`anyClientSilenced == true`, API 29+).
  - More than one recording session is active simultaneously (`activeRecordingCount > 1`).
  - Device audio mode enters `MODE_IN_CALL`, `MODE_RINGTONE`, or `MODE_IN_COMMUNICATION`.
- **`isSafeToResumeWakeWordMic(...)`**: Returns `true` only after `activeRecordingCount == 0` AND `audioMode == MODE_NORMAL` for at least **2,000 ms** continuously (preventing ping-pong mic stealing between consecutive turns in Gemini or WhatsApp).
- **`shouldYieldLiveMicOnFocusLoss(...)`**: Returns `true` when `AudioManager.AUDIOFOCUS_LOSS` occurs or device mode switches to `MODE_IN_CALL` / `MODE_RINGTONE`.

### Layer 2: `WakeWordForegroundService` (`AudioManager.AudioRecordingCallback`)
- Registers `AudioManager.AudioRecordingCallback` in `onCreate()` and unregisters it cleanly in `onDestroy()`.
- On external mic contention, sets `isOtherAppMicPaused = true`, calls `wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)` to **fully stop and release `AudioRecord`** (unlike `setPause(true)` which keeps the mic open), updates the notification to `"Mic paused — another app using mic"`, and logs `[MIC_GUARD]`.
- Launches a lightweight resume watcher that checks every `1200ms` and automatically restarts `"Hey Venom"` listening once the external app has released the mic for `2.0s`.
- **1-Tap Notification Override (For Pre-Checking Apps like Google Gemini)**: Because Google Gemini checks `activeRecordingConfigurations` *before* opening its own `AudioRecord`, users can also tap **"Pause Mic"** directly on Venom AI's persistent notification (1 tap, without opening Venom AI) to release the mic immediately before opening Gemini, and tap **"Resume Mic"** afterward.

### Layer 3: `LiveAudioEngine` (`OnAudioFocusChangeListener`)
- Attaches an `OnAudioFocusChangeListener` to `AudioFocusRequest.Builder(AUDIOFOCUS_GAIN_TRANSIENT)`.
- When permanent focus loss (`AUDIOFOCUS_LOSS`) or a cellular/VoIP call (`MODE_IN_CALL` / `MODE_RINGTONE`) preempts Venom AI, `LiveAudioEngine` cleanly stops capture/playback, releases `AudioRecord`, and notifies the optional `onExternalAudioFocusLost` callback.

## Verification & Safety
- **Zero-Touch Preservation**: `VoskWakeWordEngine` recognition grammar/matcher, WhatsApp automation, Paid Plan entitlement gates, and Custom Live Model ID (`v1.0.163`) remain completely untouched.
- **Unit Tests**: Verified by `MicrophoneCoexistencePolicyTest.kt`.
