# Venom AI — Custom Live Models & Gemini 3.8 / 4 Live Compatibility

## Overview
Venom AI's **Live Models & Speed** screen (`ModelsSectionScreen`) supports both built-in verified Gemini Live presets (`gemini-3.8-live`, `gemini-4-live`, `gemini-3.8-live-extended-thinking`, `gemini-3.1-flash-live-preview`, `gemini-2.5-flash-native-audio-preview-12-2025`) and **Custom Live Model IDs** entered manually by the user.

## Key Fixes & Capabilities (`v1.0.163`)
1. **Manual Custom Live Model ID Entry (`SectionScreens.kt`)**:
   - Users can enter any valid Gemini Live API model ID (with or without `models/` prefix — normalized automatically) directly inside **Live Models & Speed**.
   - Persisted safely via `SecurePreferences` and allowed through `PlanEntitlementEngine.isModelAllowed(...)` without overwriting to a preset (while preserving exact plan gating on built-in paid presets).
   - `VenomPresets.modelById(id)` returns a clean custom `ModelOption` descriptor for any user-entered model ID instead of falling back to `gemini-3.8-live`.
2. **`gemini-3.8-live` & `gemini-4-live` 100% Working WebSocket Setup (`GeminiLiveClient.kt`)**:
   - Uses Google's official `v1beta` `BidiGenerateContent` schema tailored for `gemini-3.8-live` and `gemini-4-live`:
     - Omits unsupported `thinkingConfig` and `speechConfig.languageCode`.
     - Omits non-default `temperature` and aggressive custom `automaticActivityDetection` overrides on `gemini-3.8-live` and `gemini-4-live` so their native calibrated telephony VAD works cleanly without `1007` or `ACTIVITY_START`-stuck turns.
3. **Same-Model Clean Compatibility Retry (`VenomViewModel.kt`)**:
   - If `gemini-3.8-live`, `gemini-4-live`, or any Custom Live Model hits a `1007` / `1008` setup/search error on its first connection attempt, Venom AI automatically retries the **exact same model** in clean compatibility mode (`compatSetupMode = true`, `includeGoogleSearch = false`) before ever falling back to another model.
   - Switching models in **Live Models & Speed** immediately clears stale fallback overrides (`liveFallbackModelOverride`, `liveCompatSetupMode`, `triedLiveFallbackModels`) and reconnects any active Live Voice session on the newly chosen model.
