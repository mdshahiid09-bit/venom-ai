## What's New in Venom Ai v1.0.32

### Update System & Changelog Engine
- **Automatic Rich Release Notes:** Every GitHub release now publishes real structured release notes from `RELEASE_NOTES.md` with automatic `git log` commit fallback.
- **Real Dynamic APK Size:** Displays actual GitHub Release APK file size before, during, and after download with post-download byte verification.
- **Formatted Markdown UI:** Clean headings, bullet points, inline code, smooth scrolling, and clickable GitHub compare links with zero raw Markdown symbols.

### Voice & AI Brain Stability
- **Instant Barge-In (`Stop` / `Ruko`):** Calibrated adaptive AEC threshold, 40ms pre-frame buffer, and 1.6s residual audio drop-gate.
- **Consistent Voice Identity:** Locked `temperature = 0.45`, validated prebuilt `voiceName`, and 16-bit PCM frame alignment to prevent mid-session voice drift.
- **AI Brain Core Engine:** Modular 10-section `SystemPromptEngine`, 21-tool `AIToolOrchestrator`, and `AIResponseValidator`.
