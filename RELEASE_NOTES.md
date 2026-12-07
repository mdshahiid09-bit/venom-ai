## What's New in Venom AI v1.0.40

### Personalization Expansion — Part 2: Customization Screen & 8 Premium ORB Styles
- **Dedicated Customization Screen:** Added **Customization** in Command Modules & Settings with live interactive state preview (`Idle`, `Listening`, `Thinking`, `Speaking`), 2-column gallery with real Compose Canvas previews, selected/saved indicators, Apply/Save, and Reset to Default.
- **8 Genuinely Distinct Live ORB Styles:** `Neon Pulse` (Default), `Aurora`, `Plasma`, `Holographic`, `Cosmic`, `Crystal`, `Minimal Glow`, and `Energy Wave` — all reacting smoothly to live voice states and audio amplitude.
- **Persistence & Battery-Safe Lifecycle:** Selected style persists across restarts via `SecurePreferences` (`KEY_ORB_STYLE`), and `VenomOrb` pauses infinite animations automatically when paused/backgrounded.
- **Automated Tests:** Added `OrbStyleTest` (4 JUnit tests) alongside the 10 `ResponsePlaybackControllerTest` tests in CI (`testDebugUnitTest`).
