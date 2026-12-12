# Venom AI — Gemini Live Native Voice Alerts & Background Guardian Architecture (v1.0.169 / Build 170)

## 1. Overview
This release resolves two critical real-device issues reported on Android 13–15 devices:
1. **Local Phone TTS Replaced with Real Gemini Live Native Voice:** Event Triggers and Incoming Message Alerts previously spoke through Android's built-in `TextToSpeech`. They now speak exclusively through **Venom's configured Gemini Live model & voice**.
2. **Minimized / Background Persistence Across Other Apps:** Minimizing Venom AI to another app (WhatsApp, YouTube, Settings, Home) previously allowed Android's Cached App Freezer to suspend `BroadcastReceiver`, `ConnectivityManager.NetworkCallback`, and `MessageAlertRuntimeBus`. Venom AI now maintains a lightweight foreground **Background Guardian** service (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`) with `android:stopWithTask="false"`.

---

## 2. Gemini Live Voice Announcement Pipeline (`VenomViewModel.speakWithGeminiLive`)

```text
Event Trigger / Message Alert fires
          │
          ▼
Is main Gemini Live session active?
   ├── YES ──► liveClient.sendTextMessage("Announce this short alert naturally in your voice...")
   │           (Spoken directly by active Gemini Live session — zero extra connection)
   │
   └── NO  ──► announceUpdateWithGeminiVoice(prompt)
               (Opens output-only GeminiLiveClient + AudioTrack at 24kHz PCM16,
                speaks using user's selected Gemini Live model & voice,
                zero mic usage, auto-closes cleanly after turn completion)
```

### Key Properties
- **Zero Robotic Phone TTS:** No `android.speech.tts.TextToSpeech` is invoked for Event Triggers or Message Alerts.
- **Zero Mic Contention:** One-shot Gemini Live announcements use an output-only `AudioTrack` (`USAGE_MEDIA`, `CONTENT_TYPE_SPEECH`) so they never hijack the microphone from calls, Wake Word, or other apps.
- **Safe Guards:** Checks for API key and active internet connectivity before opening a stream, with an 18-second safety timeout so WebSockets never leak.

---

## 3. Background Guardian Foreground Service (`LiveSessionService`)

### Manifest Configuration (`app/src/main/AndroidManifest.xml`)
- Permission added: `android.permission.FOREGROUND_SERVICE_DATA_SYNC`
- `LiveSessionService` declared with:
  - `android:foregroundServiceType="microphone|dataSync"`
  - `android:stopWithTask="false"`

### Lifecycle Modes
1. **Active Live Voice Session (`ACTION_START`):** Runs with `FOREGROUND_SERVICE_TYPE_MICROPHONE`. Persists seamlessly when the user minimizes Venom AI and switches to other apps (`onAppBackgrounded()` reinforces service state).
2. **Background Guardian Mode (`ACTION_START_BACKGROUND_GUARD`):** Runs with `FOREGROUND_SERVICE_TYPE_DATA_SYNC` (zero mic access) whenever **Event Triggers** (master ON + >=1 rule enabled) or **Messages Alerts** are enabled and no Live mic / Wake Word session is running.
3. **Auto-Cleanup (`syncBackgroundGuardianService()`):** Automatically stops the foreground service if the user turns OFF both Event Triggers and Messages Alerts (and Wake Word / Live session are inactive).

---

## 4. Modified Files Summary
| File | Change |
|---|---|
| `app/src/main/AndroidManifest.xml` | Added `FOREGROUND_SERVICE_DATA_SYNC` permission; updated `LiveSessionService` to `microphone|dataSync` and `stopWithTask="false"`. |
| `app/src/main/java/com/venomai/free/data/live/LiveSessionService.kt` | Added `ACTION_START_BACKGROUND_GUARD` & `startBackgroundGuard()` with `FOREGROUND_SERVICE_TYPE_DATA_SYNC`. |
| `app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt` | Added `speakWithGeminiLive()`, `testSpeakMessageAlertWithGeminiLive()`, and `syncBackgroundGuardianService()`; replaced all local TTS calls in Event Triggers and Message Alerts; reinforced background survival in `onAppBackgrounded()` and `stopAudioAndService()`. |
| `app/src/main/java/com/venomai/free/comms/CommsSocialStudioScreen.kt` | Wired **Test Gemini Live Voice Alert** button directly to `onTestSpeakAlert` (removed local TTS). |
| `app/src/main/java/com/venomai/free/MainActivity.kt` | Connected `onTestSpeakAlert = { viewModel.testSpeakMessageAlertWithGeminiLive() }`. |
| `gradle.properties` | Allocated 4 GB Gradle JVM & 4 GB Kotlin daemon heap (`org.gradle.workers.max=2`) and set `VENOM_GITHUB_OWNER=mdshahiid09-bit`. |

---

## 5. Real-Device Verification Checklist
1. **Event Triggers in Gemini Live Voice:**
   - Open **Menu Hub -> Event Triggers** -> tap **Test** on *Charger Connected* -> verify Venom speaks in your selected **Gemini Live AI voice** (NOT local phone TTS).
2. **Minimized Background Test (Other Apps Open):**
   - Minimize Venom AI and open **WhatsApp / YouTube / Home screen**.
   - Check notification shade: **Venom Ai • Background Guardian Active** (or **Venom Ai Live Active** if Live session is running) should be visible.
   - Plug in / unplug charger -> Venom should immediately announce in **Gemini Live voice** even while you stay inside another app.
3. **Messages Alerts in Gemini Live Voice:**
   - Open **Comms & Social Studio -> Messages** -> tap **Test Gemini Live Voice Alert** -> verify real Gemini Live voice plays cleanly.
4. **OEM Battery Tip (Xiaomi / Realme / Vivo / OnePlus):**
   - For 24/7 uninterrupted background execution on aggressive Chinese OEMs, ensure **Battery Optimization = Unrestricted** is enabled for Venom AI in Android App Info.
