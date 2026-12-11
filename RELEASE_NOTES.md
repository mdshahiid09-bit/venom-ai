# Release Notes — Venom Ai v1.0.150

## What's New
- **1-Tap Pause / Resume Mic (Fixes Gemini & Other Apps Mic Conflict)**: Added a 1-tap **Pause Mic / Resume Mic** action directly in the Hey Venom notification bar and Quick Settings tile. Tapping Pause Mic fully releases the Android microphone so Gemini, WhatsApp voice notes, and recorders work without *"another app is using the microphone"* errors, while 1 tap on Resume Mic restarts Hey Venom instantly.
- **Reliable Auto-Publish In-App Update Trigger**: Updated the GitHub Actions release workflow so bumping `versionName` on `main` automatically creates and publishes the `--latest` GitHub Release (triggering in-app forced updates every time without skipping), plus added `Cache-Control: no-cache` to `GitHubUpdateManager`.
- **Includes all v1.0.149 fixes**: Verified `Hey Venom` wake word baseline (`docs/WAKE_WORD_PASS.md`), zero hardcoded image/video models, Fetch Live Image & Video Models, 404 auto-heal, and OpenRouter image modalities.
