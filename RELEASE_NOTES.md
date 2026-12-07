## What's New in Venom AI v1.0.42

### Personalization Expansion — Part 3: Gemini Live Voice Studio
- **Verified Gemini Live Voice Catalog (`VoiceCatalog.kt`):** 8 official prebuilt HD voices supported across all Gemini Live models — **Male (4):** `Fenrir`, `Charon`, `Puck`, `Orus`; **Female (4):** `Aoede`, `Kore`, `Leda`, `Zephyr`.
- **Dedicated Voice Studio Screen (`VoiceStudioScreen.kt`):** All / Male / Female filter tabs, tone tags, descriptions, Apply & Save, Reset (`Fenrir`), safe Live session reconnect on voice change, and honest **"Test in Live Session"** (zero fake offline samples).
- **Strict Validation & Girlfriend Mode Prep:** Unsupported voice IDs return clear errors without silent fallback; female-only voice pool (`Aoede`, `Kore`, `Leda`, `Zephyr`) and `girlfriendVoiceName` preference prepared for Part 6.
- **Automated Tests:** Added `VoiceCatalogTest` (5 JUnit tests — **19 total automated tests** in CI).
