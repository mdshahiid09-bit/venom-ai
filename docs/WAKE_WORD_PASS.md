# Hey Venom Wake Word Detection — Verified Passing Baseline (v1.0.148)

**Status:** PASSED & VERIFIED ON DEVICE

## Working Architecture
- **Capture Engine (`VoskWakeWordEngine.kt`)**: Uses Vosk's proven `org.vosk.android.SpeechService` (16kHz `VOICE_RECOGNITION`) with `setWords(true)` and final-result-only triggering.
- **Loudspeaker Media Guard (`WakeWordForegroundService.kt` + `VoskWakeWordEngine.kt`)**:
  - Polls `AudioManager.isMusicActive` (never `activePlaybackConfigurations`, which stays non-empty when YouTube/Spotify is paused in background).
  - When audio is actively playing on the phone loudspeaker (`LOUDSPEAKER_MEDIA_ACTIVE`), pauses `SpeechService` (`service.setPause(true)`) and resets recognizer buffer (`PAUSED_FOR_MEDIA`), then auto-resumes `1200ms` after playback stops.
  - When playing on wired/Bluetooth headsets (`HEADSET_MEDIA_ACTIVE`), keeps listening active with stricter confidence (`0.65` avg / `0.50` min-word).
- **Grammar & Verification (`WakeWordMatcher.kt`)**:
  - Constrained grammar: `["hey venom", "hey man", "heaven", "seven", "even", "[unk]"]` (never splits standalone `"hey"` / `"venom"`).
  - Verified thresholds: `DEFAULT_MIN_AVG_CONFIDENCE = 0.55f`, `DEFAULT_MIN_WORD_CONFIDENCE = 0.40f`, `DEFAULT_COOLDOWN_MS = 3000L`, `durationSec` in `0.20s..3.00s`, max 1 stray `[unk]`.

## Do-Not-Regress Rules
1. Do NOT replace `SpeechService` with raw `AudioRecord(VOICE_COMMUNICATION)` (causes silent/filtered mic on background foreground services).
2. Do NOT add standalone `"hey"` or `"venom"` into `CONSTRAINED_GRAMMAR_JSON`.
3. Do NOT use `AudioManager.activePlaybackConfigurations` for media pause detection.
4. Keep unit tests in `VoskWakeWordTest.kt` green.
