# Venom AI — Execution & Upgrade Roadmap (`UPGRADE_ROADMAP.md`)

Prioritized repair and production-hardening plan inside `/data/data/com.termux/files/home/projects/venom-ai`.

---

## Stage 4: P0 Security & Stability Hardening
1. **Release Signing Safety (`app/build.gradle.kts`):** Remove silent `debug` keystore fallback on `release` build type so release artifacts never accidentally ship with debug keys.
2. **Eliminate Plaintext Secret Fallbacks:** Upgrade `EncryptedSharedPreferences` creation across `SecurePreferences`, `TaskAgentConfigStore`, `WhatsAppBridgeConfigStore`, `AppLockEngine`, `DirectTlsSmtpEngine`, `OwnerVoiceStore`, `VoiceProfileStore`, `SecretGirlfriendEngine`, and `MusicYouTubeEngine` to recover cleanly via Android Keystore reset instead of silent plaintext XML downgrade.
3. **Complete Secret Redaction & Stop RTDB Key Leak:** Add Chat Vision, Task Agent, and SMTP secrets to `SecurePreferences.allStoredSecrets()`; remove `geminiKeyPreview` from `RemoteUserAccountRecord` sync in `VenomViewModel`.
4. **Update APK Signing Verification (`GitHubUpdateManager`):** Verify APK signing certificate SHA-256 matches the installed package before installer handoff; add cooperative coroutine cancellation checks; use `ic_venom_notif`.
5. **Voice Guardian Fail-Closed & Window Fix (`VoiceGuardianEngine`):** Remove `isOwner = true` fail-open fallback; decouple streaming gate/barge-in minimum window (`MIN_LIVE_VERIFY_MS`) from 1200ms enrollment floor.
6. **Admin Panel XSS Sanitization (`admin-panel-whatsapp/index.html`):** Escape dynamic strings before DOM insertion.

## Stage 5: AI Engine, Tools, Voice, Memory & Quota Repairs
1. **Tool Count & Routing Completeness (`GeminiLiveClient`, `VenomViewModel`):** Fix `getLiveDeclaredToolNames()` to include all **67** declared tools; implement `run_website` execution handler (`start`/`stop`/`refresh`/`open_chrome`/`status`).
2. **Voice Gate & MFCC Pipeline (`VoiceGateStateMachine`, `SpeakerEmbeddingEngine`):** Cap `verifyBuffer` cleanly on unvoiced frames; fix unused `mfccNormFrames` so all acoustic embedding dimensions carry real signal.
3. **Bluetooth & Audio Hot-Swap (`LiveAudioEngine`):** Add `< API 31` `startBluetoothSco()` routing and lifecycle-safe `AudioDeviceCallback` hot-swap listener.
4. **Background Activity Launches & Phone/WA/YT Tools (`DeviceToolsExecutor`, `Phase6CommunicationSosTools`, `VenomAccessibilityService`):** Route all `startActivity` calls via safe main-thread launcher; fix `+91` blind dialing prefix; convert WhatsApp auto-send to an honest awaitable confirmation (`CompletableDeferred`) instead of fire-and-forget `Unit`; harden YouTube accessibility playback (ad-skip & verification).
5. **Server-Time Quota Keys (`SecurePreferences`, `VenomViewModel`):** Use `AntiCheatDeviceLock.currentIstDateKey(serverTimeOffsetMs)` everywhere for daily Voice & GF quota tracking.
6. **Bridge Sync (`venom_agy_bridge.mjs`):** Synchronize `scripts/venom_agy_bridge.mjs` and `app/src/main/assets/venom_agy_bridge.mjs`.

## Stage 6: Build Studio (Website Mode), Firebase & UI/UX Polish
1. **Build Studio Scope Alignment (`VenomProjectsManager`, `MyProjectsGridScreen`, `TasksTabContent`, `SystemPromptEngine`):** Remove contradictory local/APK build references, enforce website/document/ZIP scope with `:8788` preview, project cards & clean Material icons (zero terminal in Build Studio UI).
2. **Mandatory vs Optional Update Enforcement (`MainActivity`, `ForcedUpdateScreen`, `VenomViewModel`):** Honor RTDB `versionPolicy.forceUpdate` / `minVersionCode` for non-skippable mandatory updates while keeping optional updates skippable.
3. **Firebase RTDB Concurrency (`FirebaseRtdbRepository`):** Convert `claimOrVerifyDeviceBinding` from read-then-write to atomic `runTransaction`.
4. **UI/UX & Copy Accuracy (`BuyPlanScreen`, `SectionScreens`, `TaskAgentSettingsScreen`):** Update `8 voices` copy to dynamic `30 voices`, align legacy voice list with `VoiceCatalog`, replace raw Unicode/emoji placeholders with Material icons.

## Stage 7: Verification, GitHub Actions CI & Documentation Sync
1. **Expand JUnit Suite (`app/src/test/`):** Add regression tests covering Voice Guardian fail-closed & 480ms live windows, `VoiceGateStateMachine` cap, `GeminiLiveClient` 67-tool count, `run_website` validation/routing, `SpeakerEmbeddingEngine` features, `ForcedUpdate` policy, and server IST quota keys.
2. **GitHub Actions Cloud CI:** Trigger & verify `testDebugUnitTest`, `lintDebug`, `assembleDebug`, and `assembleRelease` (without wasting local phone resources), and verify APK certificate fingerprint.
3. **Sync Mandatory Docs:** Reconcile `AGENTS.md`, `README.md`, `ARCHITECTURE.md`, `DIAGNOSIS.md`, `FEATURE_STATUS.md`, `BUG_REPORT.md`, `RELEASE_NOTES.md`, `PROGRESS.md`, and `docs/`.
