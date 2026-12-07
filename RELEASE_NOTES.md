## What's New in Venom AI v1.0.48

### App Launch Fix (Zero Fake Claims) & Multi-Task 1-Command Upgrade
- **Android 14/15 App Launch Fix (`DeviceToolsExecutor.kt` + `VenomAccessibilityService.kt` + `AndroidManifest.xml`):** Added `QUERY_ALL_PACKAGES` visibility, expanded 25+ known app package fallbacks, upgraded `PendingIntent` + `ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED` for Android 14/15, and blocked silent Background Activity Launch fake claims by verifying foreground/Accessibility/Overlay capability before reporting success.
- **Multi-Task 1-Command Execution (`AIToolOrchestrator.kt` + `SystemPromptEngine.kt`):** Upgraded `MAX_TOOLS_PER_TURN` from `4` to `6`, added a `150ms` settle pause between device controls and foreground app launches, and instructed Gemini Live to emit all requested tool calls together and report exact per-task success/failure honestly.
