## What's New in Venom AI v1.0.47

### Permanent Background Noise Interruption Fix
- **Dual Adaptive Noise-Floor DSP (`AdvancedVoiceActivityDetector.kt`):** Added active-playback ambient noise-floor tracking (`playbackAmbientFloor`) so fan, traffic/horns, TV, background music, and nearby chatter starting mid-response adapt smoothly instead of falsely interrupting AI speech, while idle soft speech (`minListeningRms = 0.024f`) remains responsive.
- **Sustained Voiced Barge-In & Cooldown (`LiveAudioEngine.kt`):** Confirmed genuine user speech requires 240ms (6 frames, >=4 voiced pitch frames) backed by a 200ms pre-speech ring buffer and 650ms cooldown, plus zero-GC pre-allocated silence gating and post-turn VAD reset (`resetVadForNextTurn()`).
- **Proper Android Audio Focus (`LiveAudioEngine.kt`):** Added `AudioFocusRequest` (`USAGE_VOICE_COMMUNICATION` / `CONTENT_TYPE_SPEECH`) acquire on session start and clean abandon on stop for Android 12–15 OEM stability (including Vivo/FuntouchOS).
- **Automated DSP Regression Tests (`AdvancedVoiceActivityDetectorTest.kt`):** Added 10 PCM DSP unit tests (**34 total automated JUnit tests** in CI).
