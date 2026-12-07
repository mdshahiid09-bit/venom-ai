# Venom AI — Advanced Personalization Expansion Roadmap (Separate 8-Part Plan)

> **Scope Note:** This is a separate 8-part feature expansion roadmap for **Venom AI** (`com.venomai.free`, baseline `v1.0.39` / `versionCode = 40`). It does **not** overwrite or replace the main Venom AI core roadmap in `AGENTS.md`.

---

## 1. Existing Project Audit Summary (Code-Verified on `v1.0.39`)

- **Codebase Scale:** 40 main Kotlin files, 1 JUnit test file (10 automated tests), 39 XML resources, 17 official PNG branding assets.
- **Core Stack:** Kotlin + Jetpack Compose (BOM `2024.12.01`) + Material 3 + OkHttp 4.12 + Kotlinx Serialization + `security-crypto` (`EncryptedSharedPreferences`) + single `VenomViewModel` (`StateFlow<VenomUiState>`).
- **Locked Invariants (Preserved Across All 8 Parts):**
  - Package ID `com.venomai.free`, permanent release keystore signing, GitHub Releases OTA updater (`GitHubUpdateManager` + `ForcedUpdateScreen`).
  - Immutable `DeveloperIdentity` (`APP_NAME = "Venom AI"`, `ASSISTANT_NAME = "Venom AI"`, `DEVELOPER_NAME = "Shahid"`). No personalization feature may ever rename the app, assistant, or developer.
  - Firebase restrictions locked (no Firebase Auth, no Firebase Storage, no end-user login/signup; no Firebase changes in this expansion).
  - Existing Gemini Live voice, 21 device/memory tools, 11/11 Permission Manager, pitch-periodicity DSP VAD (`v1.0.36`), and exactly-once `ResponsePlaybackController` (`v1.0.39`) stay intact.

---

## 2. Component Readiness Matrix (Code-Verified)

| Capability | Status | Existing Codebase Asset | Reuse / Gap Notes |
| :--- | :--- | :--- | :--- |
| **Navigation & Menu Hub** | Fully Working | `AppScreen` (`VenomModels.kt`), `MenuHubScreen.kt`, `SettingsScreen.kt`, `MainActivity.kt`, `VenomViewModel.navigateTo/navigateBack` | Reuse `AppScreen` sealed interface + `SectionScaffold` + `SectionNavCard` directly for the 4 new dedicated screens. |
| **Local Storage** | Fully Working | `SecurePreferences.kt` (`configPrefs` + `EncryptedSharedPreferences`), `MemoryStore.kt` (atomic `memory.json`, max 200) | Extend `SecurePreferences` with typed personalization preferences (or a single atomic JSON file for User Profile) — no duplicate managers. |
| **System Prompt Assembly** | Fully Working | `brain/SystemPromptEngine.kt` (10 modular runtime sections, `LIVE_VOICE` vs `TEXT_CHAT`, `DeveloperIdentity` lock) | Reuse and inject Personal Info, Global Custom Instructions, and Girlfriend Mode cleanly as runtime sections (always below `[1. PERMANENT IDENTITY LOCK]`). |
| **Tool Orchestration** | Fully Working | `brain/AIToolOrchestrator.kt` + `DeviceToolsExecutor.kt` + `GeminiLiveClient.buildTools()` (21 tools) | Reuse directly to add safe AI Agent settings-control tools (theme, orb style, voice, personality, Girlfriend Mode toggle, etc.) with validation and honest error reporting. |
| **Gemini Live Voices** | Fully Working | 6 official prebuilt voices in `VenomPresets.voices` (`Fenrir`, `Kore`, `Zephyr`, `Puck`, `Charon`, `Aoede`) | Reuse strictly supported voices (`Kore`, `Aoede`, `Zephyr` for warm/female-leaning Companion/Girlfriend mode; `Fenrir`, `Charon`, `Puck` for others). Never fake unsupported voices. |
| **ORB Visual Component** | Partial | `ui/components/VenomOrb.kt` (1 fixed clay/pastel gradient style, reactive to `inputAmplitude`/`outputAmplitude`) | Reusable core animation/Canvas; needs configurable `OrbStyle` & accent palette parameter (no rewrite). |
| **Theme System** | Partial | `ui/theme/Theme.kt` (`VenomColors`, `VenomClayColorScheme` — currently single light clay palette) | Needs configurable theme/accent presets (`Clay Light`, `Obsidian Dark`, `Cyber Neon`, `Rose Aurora`, etc.) wired cleanly via `CompositionLocal` / theme state without breaking existing screens. |
| **Custom Instructions** | Partial | `PersonaSectionScreen` (`settings.systemInstruction` single string) | Reusable foundation; needs dedicated **Global Custom Instructions** screen with structured rules (tone, response length, language preference, do/don't rules, enable/disable toggle, reset) + `DeveloperIdentity.sanitizeCustomInstruction()` guard. |
| **Customization Screen** | Missing | None (no Theme/ORB/UI style picker yet) | Plan dedicated `AppScreen.CustomizationSection` + `CustomizationScreen.kt`. |
| **Personal Information Screen** | Missing | Only unstructured `MemoryStore` facts | Plan dedicated `AppScreen.PersonalInfoSection` + `PersonalInfoScreen.kt` (structured user profile: nickname, preferred language, profession/interests, timezone/city, birthday, consent toggle, edit/clear all). |
| **Girlfriend Mode Screen** | Missing | Only generic `VoicePersonalityOption` presets | Plan dedicated `AppScreen.GirlfriendModeSection` + `GirlfriendModeScreen.kt` (opt-in toggle, tone/affection style, optional nickname for user, supported female voice picker `Aoede`/`Kore`/`Zephyr`, warm companion prompt layer, healthy boundaries & instant disable). |
| **AI Agent App-Settings Controls** | Missing | Tools currently control Android device + memory only | Plan controlled AI tools to update supported app settings (theme, orb style, voice, personality, Girlfriend Mode, VAD preset, loudspeaker) via `VenomViewModel` callback, while strictly blocking locked identity & system permissions. |

---

## 3. Planned Architecture (Simple, Reuse-First, Zero Bloat)

- **Single ViewModel Preserved:** Continue using `VenomViewModel` + `VenomUiState` (zero duplicate ViewModels or services).
- **Models (`data/model/PersonalizationModels.kt`):**
  - `AppThemeStyle`, `OrbVisualStyle`, `CustomizationConfig`
  - `UserPersonalProfile` (name/nickname, age/birthday optional, profession, interests, location/city, preferredLanguage, notes, `shareWithAi: Boolean`)
  - `GlobalCustomInstructionsConfig` (enabled, responseStyle, preferredLength, customRules, avoidTopics)
  - `GirlfriendModeConfig` (enabled, companionTone, userPetName, preferredVoiceId, proactiveWarmth)
- **Persistence:** Store personalization configs cleanly inside existing `SecurePreferences.kt` (JSON-serialized via existing `kotlinx.serialization.json.Json`) so backup/reset/restore stays unified.
- **Prompt Injection Order (`SystemPromptEngine.kt`):**
  1. `[1. PERMANENT IDENTITY LOCK]` (`Venom AI` / `Shahid` — always highest priority, immutable)
  2. `[2. PERSONALITY & COMPANION MODE]` (standard Voice Personality OR opt-in Girlfriend Mode overlay)
  3. `[3. LANGUAGE]`
  4. `[4. USER PROFILE]` (injected ONLY when `UserPersonalProfile.shareWithAi == true` and fields are non-empty)
  5. `[5. GLOBAL CUSTOM INSTRUCTIONS]` (injected ONLY when enabled, always passed through `DeveloperIdentity.sanitizeCustomInstruction()`)
  6. Existing Intelligence, Context, Memory, Tool Calling (including new safe App-Settings AI tools), Formatting, Error Handling, Safety sections.
- **Dedicated Screens (`AppScreen` + `MenuHubScreen` + `SettingsScreen`):**
  - `ui/screens/CustomizationScreen.kt` (`AppScreen.CustomizationSection`)
  - `ui/screens/PersonalInfoScreen.kt` (`AppScreen.PersonalInfoSection`)
  - `ui/screens/GlobalInstructionsScreen.kt` (`AppScreen.GlobalInstructionsSection`)
  - `ui/screens/GirlfriendModeScreen.kt` (`AppScreen.GirlfriendModeSection`)

---

## 4. 8-Part Delivery Sequence

1. **Part 1 (Current — Complete):** Existing Project Audit, Reusable Component Matrix & Architecture Plan (`PERSONALIZATION_ROADMAP.md` + `AGENTS.md`).
2. **Part 2:** Personalization Data Models, `SecurePreferences` Persistence & Unit Tests.
3. **Part 3:** Dedicated **Customization** Screen (Themes, Accent Palettes & Multi-Style `VenomOrb`).
4. **Part 4:** Dedicated **Personal Information** Screen (Consent-Gated Structured Profile + Edit/Delete Controls).
5. **Part 5:** Dedicated **Global Custom Instructions** Screen (Structured Directives + Identity-Lock Sanitization).
6. **Part 6:** Dedicated **Girlfriend Mode** Screen (Opt-In Warm Companion Persona + Supported Voice Integration + Boundaries).
7. **Part 7:** **AI Agent App-Settings Controls** (Voice/Chat Tool Integration for Supported App Settings + Safety Guards).
8. **Part 8:** End-to-End Regression, Automated Unit Tests, Polish & Final Release Verification.
