## What's New in Venom AI v1.0.50

### Duplicate Transcript Fix & Active Global Custom Instructions Enforcement
- **Fixed Missing Profile & Custom Instructions on Live Start (`VenomViewModel.kt`):** Wired `userProfile` and `customInstructions` into the main `toggleLiveSession()` `liveClient.connect(...)` call so every fresh Gemini Live session immediately receives your saved Personal Info and Global Custom Instructions.
- **High-Priority Custom Instructions Placement (`SystemPromptEngine.kt`):** Elevated sanitized Global Custom Instructions right below `[1. PERMANENT IDENTITY LOCK]` with strict adherence framing so `gemini-4-live` and `gemini-3.8-live` consistently follow every valid preference on every turn.
- **Thread-Safe Zero-Duplicate Live Transcript (`VenomViewModel.kt`):** Added `transcriptLock` synchronization around `pendingUserTranscript` / `pendingModelTranscript`, cumulative transcription chunk handling, and a 5-second identical-bubble deduplication guard so spoken turns never appear twice.
