# Venom AI — Advanced Personalization Expansion Roadmap (Complete 8-Part Spec)

> **Scope Note:** Separate 8-part feature expansion roadmap for **Venom AI** (`com.venomai.free`). Does **not** overwrite the main Venom AI roadmap in `AGENTS.md`. Each Part is implemented, tested, built, and confirmed sequentially one at a time.

---

## Global Rules (Locked Across Parts 1–8)
- Work strictly inside existing `com.venomai.free` repo; preserve release keystore signing, OTA updater, Gemini Live, 21 tools, 11/11 Permission Manager, pitch-periodicity DSP VAD (`v1.0.36`), and exactly-once `ResponsePlaybackController` (`v1.0.39`).
- Reuse `VenomViewModel`, `SecurePreferences`, `MemoryStore`, `SystemPromptEngine`, `AIToolOrchestrator` — zero duplicate ViewModels, services, or managers.
- Immutable `DeveloperIdentity` lock (`APP_NAME = "Venom AI"`, `ASSISTANT_NAME = "Venom AI"`, `DEVELOPER_NAME = "Shahid"`) cannot be overridden by any personalization setting, custom instruction, or companion mode.
- Firebase restrictions locked (no Firebase Auth, no Firebase Storage, no end-user login/signup; no Firebase changes in this expansion).
- Only verified supported APIs/voices — zero dummy data, fake voices, fake permission grants, or placeholder screens.

---

## 8-Part Implementation Plan & Status

### Part 1 — Existing Project Audit & Architecture Plan — **DONE** (`v1.0.39` baseline)
- Audited all 40 main Kotlin files, 1 JUnit test suite (10 tests), 39 XML resources, 17 official PNG assets.
- Mapped reusable vs. partial vs. missing components and created separate `PERSONALIZATION_ROADMAP.md` + `AGENTS.md` Section 13.

### Part 2 — Customization Screen & Premium ORB Styles — **DONE** (`v1.0.40`, `versionCode = 41`)
- Added `OrbStyle.kt` with 8 genuinely distinct Compose `Canvas` ORB styles (`Neon Pulse`, `Aurora`, `Plasma`, `Holographic`, `Cosmic`, `Crystal`, `Minimal Glow`, `Energy Wave`).
- Added lifecycle-aware `VenomOrb.kt` (`ON_PAUSE`/`ON_STOP` pauses infinite animations), dedicated `CustomizationScreen.kt` (live state preview `Idle`/`Listening`/`Thinking`/`Speaking`, 2-column live gallery, Apply/Save, Reset), `SecurePreferences` persistence (`KEY_ORB_STYLE`), and `OrbStyleTest.kt` (4 unit tests).

### Part 3 — Gemini Live Voice Studio — **DONE** (`v1.0.42`, `versionCode = 43`)
- Inspect and verify only actually supported Gemini Live voices (zero invented voice names) grouped by reliable Male/Female categories (`Fenrir`, `Charon`, `Puck` vs. `Aoede`, `Kore`, `Zephyr`).
- Dedicated **Voice Studio** screen with voice name, description, selected state, Apply/Save, Reset, and honest preview behavior (no fake samples; safe Live-session test only if supported).
- Persist selected voice, handle reconnect cleanly with clear user notice, prepare female-only allowed voice list for Part 6 (zero male voices in Girlfriend Mode), and handle invalid/unavailable voice errors without silent unrelated fallback.

### Part 4 — Personal Information & User Profile Memory — **DONE** (`v1.0.44`, `versionCode = 45`)
- Dedicated **Personal Information** menu screen with optional fields: **Name**, **Nickname**, **Gender**, **Date of Birth (DOB)**, **Religion** (`Muslim`, `Hindu`, `Sikh`, `Christian`), **Occupation** (free text), and **Additional personal information** (length-limited).
- Save, Edit, per-field Clear, and Clear All (with confirmation).
- Recall accurately in AI context without guessing missing fields; calculate **Age dynamically from DOB** (never store stale age); respectful educational religion handling without stereotyping or false encyclopedia claims; keep **Religion and Language strictly independent**; zero profile data in logs.

### Part 5 — Global Custom Instructions (2500 Characters) — **DONE** (`v1.0.49`, `versionCode = 50`)
- Dedicated **Custom Instructions** screen with text input, **2500-character max**, live counter, Save, Edit, Clear, confirmation, and saved/unsaved status.
- Apply globally across AI Chat and Gemini Live via `SystemPromptEngine` (explaining clearly if Live reconnect is needed).
- Strict priority hierarchy: custom instructions are user preferences (never executable code) and can never override `Venom AI` identity, `Shahid` developer lock, security/privacy, permissions, or tool safety; reject prompt-injection bypasses; persist locally and remove cleanly on Clear.

### Part 6 — Advanced Girlfriend Mode — **PENDING**
- Dedicated premium **Girlfriend Mode** screen (optional AI companion mode; never claims to be a real human or encourage unhealthy dependency):
  - Main ON/OFF toggle + status, custom girlfriend display name (used only inside this mode; never alters official `Venom AI` / `Shahid` identity), **female-only verified Gemini Live voices** (runtime validated; never fall back to male voice), conversation style/preferences, emotional expression style/intensity (happiness, care, encouragement, playfulness, empathy), Save & Reset.
  - Default Hinglish language; separate normal Venom AI voice setting preserved cleanly when toggling OFF.
  - Supported voice commands (`Girlfriend Mode on/off`, `Change girlfriend name`, `Change girlfriend voice`) via shared settings action layer with confirmation for important changes; zero duplicate Live sessions/audio playback on mode toggle.

### Part 7 — AI Agent: Settings & Permission Controls — **PENDING**
- Reuse existing `AIToolOrchestrator` & `DeviceToolsExecutor` (no duplicate agent system) to execute typed, allowlisted, validated in-app actions synced with UI state:
  - *"ORB change karo"*, *"Customization kholo"*, *"Voice change karo"*, *"Girlfriend Mode on/off"*, *"Mera nickname update karo"*, *"Meri custom instructions dikhao"*, *"Settings kholo"*, *"Meri saved profile information batao"*.
- Real Android permission status inspection + honest explanations (feature, benefits, privacy risks, optional vs. required, impact of denial); launch runtime prompt or Android special-permission settings ONLY after clear user request/confirmation in foreground UI (never claim granted without Android confirmation; respect denial).
- Strict action allowlist, parameter validation, confirmation for sensitive actions, zero arbitrary shell/device execution, zero sensitive content in logs, honest capability boundaries.

### Part 8 — Final Integration & Regression Testing — **PENDING**
- Full end-to-end verification of Parts 1–7 checklist (Customization/ORB, Voice Studio, Personal Info + DOB/Age + Religion/Language separation, 2500-char Custom Instructions, Girlfriend Mode + female-only voice + custom name isolation, AI Agent controls + real permission status).
- Full regression test of existing AI Chat, Gemini Live, Live Transcript, mic state, barge-in/cough VAD, duplicate playback protection, memory, settings, GitHub OTA updater, and `Venom AI`/`Shahid` identity locks.
- Lifecycle/offline/security audit, clean Gradle build + unit tests, updated `AGENTS.md` & `PERSONALIZATION_ROADMAP.md`, version bump, APK copy & backup, and honest PASS/FAIL/NOT TESTED final report.
