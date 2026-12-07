## What's New in Venom AI v1.0.39

### Duplicate Voice Playback Permanent Fix (Exactly-Once Audio Controller)
- **Centralized `ResponsePlaybackController.kt`:** Tracks every AI response with a unique `(sessionId, responseId)` lifecycle (`IDLE → ACTIVE → PLAYING → COMPLETED | CANCELLED`), rejecting duplicate chunk callbacks, late post-completion audio, and stale reconnect replays while allowing genuine repeated user questions to play normally.
- **Per-Response Audio Tracking (`GeminiLiveClient.kt`):** Assigns unique sequential response IDs and chunk indexes to every `modelTurn` audio stream, cleanly finalizing on `turnComplete` or `interrupted` while keeping text/transcript events strictly for UI display.
- **Echo-Tail Isolation (`LiveAudioEngine.kt`):** Extended post-playback echo gate to `780ms`, clears `idlePreBuffer` during echo tail, and requires voiced human pitch periodicity to break out — eliminating speaker-tail self-trigger repeats.
- **Automated Unit Tests (`ResponsePlaybackControllerTest.kt`):** Added 10 JUnit tests executed automatically in GitHub Actions CI (`testDebugUnitTest`).
