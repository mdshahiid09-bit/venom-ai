# ROADMAP.md — Venom AI Original Main 8-Part Roadmap

> **Note:** This tracks the **Original Main 8-Part Roadmap** for Venom AI (`com.venomai.free`).  
> The separate Personalization Expansion (Parts 1–6 completed through `v1.0.54`) is tracked independently in `PERSONALIZATION_ROADMAP.md`.  
> **Admin Panel Sequencing Rule (Owner Confirmed):** The separate native Android Admin Panel will be built **only after** the Venom AI end-user app is complete and production-ready.

---

## Status Legend
- **PLANNED** — Scoped in roadmap; not yet started.
- **IMPLEMENTED** — Code & documentation completed in repository; awaiting CI build/tests and physical device verification.
- **TESTED (CI)** — Automated Gradle build & unit tests passed on GitHub Actions.
- **VERIFIED (DEVICE)** — Installed and confirmed working on physical Android device by owner.

---

## Original Main 8-Part Roadmap

| Part | Title | Status | Notes |
| :---: | :--- | :---: | :--- |
| **Part 1** | Master Foundation & Project Architecture | **VERIFIED (DEVICE, `v1.0.55`)** | Full codebase audit completed; `ARCHITECTURE.md`, `ROADMAP.md`, and reconciled `AGENTS.md` delivered. Firebase RTDB, Licensing, and Admin Panel boundaries documented only (not activated). CI & device verification pending. |
| **Part 2** | Advanced AI Brain & Context Engine | **VERIFIED (DEVICE, `v1.0.55`)** | Reused & upgraded existing `brain/` layer (`AIBrain`, `AIContextProvider`, `AIToolOrchestrator`, `SystemPromptEngine`): bounded context (`20` turns / `4000` chars), `memoryPaused` privacy enforcement, identity-override filtering, `12s` per-tool timeout + strict `CancellationException` propagation, `DuplicateRequestGuard`, and 12 new JUnit tests in `AIBrainEngineTest.kt` (56 total CI tests across 8 files). CI & device verification pending. |
| **Part 3** | Firebase Spark RTDB Integration & Remote Config | **VERIFIED (CI & DEVICE, `v1.0.56`)** | Integrated `venom-ai-pro` RTDB (`asia-southeast1`) + privacy-conscious Analytics ONLY (zero Storage, zero end-user Auth). Added `FirebaseRtdbPaths`, `FirebaseRtdbModels`, `FirebaseRtdbRepository` (60s cooldown + offline cache + listener cleanup), `VenomAnalytics`, `firebase/database.rules.json`, `FIREBASE_RTDB_SCHEMA.md`, and 10 JUnit tests (`66` total CI tests). CI & device verification pending. |
| **Part 4** | Plans (`FREE` / `PRO` / `MAX`) & License Verification Core | **IMPLEMENTED (`v1.0.58` — Plan-Wise Entitlements Integrated)** | Added `CustomerLicenseModels` (`LicenseEvaluator`, `EvaluationType`, `LicenseHistoryEntry`), `PlansLicenseScreen` (real RTDB plan catalog, key activation/re-verify, evaluation badges, owner support links, history, guide), `EncryptedSharedPreferences` license/device ID storage, and AI prompt plan awareness (`74` total CI JUnit tests). CI & device verification pending. |
| **Part 5** | Feature Entitlements, Usage/Rate Limits & Upgrade Flows | **PLANNED** | Not started. Plan-aware feature gating, local + RTDB-synced entitlements, manual owner payment verification flow (zero fake payment success). |
| **Part 6** | End-User App Polish, Stability & Production Hardening | **PLANNED** | Not started. Full regression hardening, offline resilience, telemetry, and release readiness for Venom AI end-user app. |
| **Part 7** | Separate Native Android Admin Panel (Foundation & Auth) | **PLANNED (DEFERRED)** | Deferred until Venom AI user app is complete and production-ready. Separate Android app with Email/Password + authorized Google Sign-In + Firebase UID allowlist. |
| **Part 8** | Admin Panel License Management, Remote Config & Audit Logs | **PLANNED (DEFERRED)** | Deferred until Venom AI user app is complete and production-ready. Separate Admin Super License namespace, license lifecycle controls, and auditable admin logs. |
