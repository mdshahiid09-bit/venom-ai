# Venom AI — Release, Crash Prevention & API Key Verification Guide

This document locks in every permanent engineering guardrail learned from the `v1.0.207`–`v1.0.211` startup crash, duplicate GitHub Release tag, and Gemini API Key HTTP 404 incidents. Follow these rules on every future update (human or Antigravity CLI `agy`).

---

## 1. GitHub Actions Release Tag Rule (Never Reuse an Existing `versionName`)

### Why the bug happened
`.github/workflows/build-release.yml` intentionally skips publishing on `main` pushes if a GitHub Release with the same `v<versionName>` tag already exists:
```bash
if [ "$IS_MAIN_AUTO" = "true" ] && gh release view "$TAG_NAME" >/dev/null 2>&1; then
  echo "Release $TAG_NAME already exists on GitHub; skipping duplicate publish on main push."
  exit 0
fi
```
If `app/build.gradle.kts` still has a `versionName` whose tag already exists on GitHub, the CI build succeeds GREEN **without uploading new APKs**, and `gh release download` keeps downloading the old broken APK.

### Permanent Prevention Checklist
1. **Always check existing tags before bumping**:
   ```bash
   git tag --list | sort -V | tail -n 5
   ```
2. **Always increment BOTH `versionCode` and `versionName`** in `app/build.gradle.kts` to a brand-new unused version before pushing to `main`.
3. **Always download using the explicit release tag**:
   ```bash
   gh release download v1.0.XXX --repo mdshahiid09-bit/venom-ai -p "*.apk" -D "/storage/emulated/0/AVenom" --clobber
   ```
4. **Uninstall before switching Debug <-> Release** on Android so old Android Keystore entries never conflict.

---

## 2. Android 14/15 (`targetSdk 35`) Zero-Crash Startup Rules

### Rule A: Hardened `EncryptedSharedPreferences` Everywhere
Every single store that calls `EncryptedSharedPreferences.create(...)` (`SecurePreferences`, `FavoriteContactsRepository`, `AppLockStore`, `SmtpEmailStore`, `MusicYouTubeStore`, `SecretGirlfriendStore`, `VoiceProfileStore`, `OwnerVoiceStore`, `TaskAgentConfigStore`) MUST:
1. Wrap `MasterKey.Builder` + `EncryptedSharedPreferences.create` in `try { ... } catch (_: Throwable)` (NEVER `Exception` alone, because Keystore/Tink can throw `Error`/`RuntimeException` subclasses).
2. On failure, delete the corrupted encrypted prefs file (`context.deleteSharedPreferences(PREFS_NAME)`).
3. Fall back to a **separate** plain SharedPreferences file (`"${PREFS_NAME}_fallback"`) — NEVER read an encrypted XML file with plain `getSharedPreferences(PREFS_NAME)` (causes `ClassCastException`).

### Rule B: Foreground Services on `targetSdk 35`
Every `Service.startForeground(...)` call (`VenomBridgeService`, `LiveSessionService`, `VenomEventTriggersService`, `WakeWordForegroundService`) MUST:
1. Declare matching `android:foregroundServiceType` in `AndroidManifest.xml`.
2. Pass the explicit `ServiceInfo.FOREGROUND_SERVICE_TYPE_*` flag on API 29+ inside `runCatching { ... }`.

### Rule C: BroadcastReceivers on Android 14+
Every dynamic `registerReceiver` MUST use `ContextCompat.registerReceiver(..., ContextCompat.RECEIVER_NOT_EXPORTED)` (or `RECEIVER_EXPORTED` only for system-wide external broadcasts).

### Rule D: Always-On Crash Diagnostics (`VenomCrashGuard` + `CrashDisplayActivity`)
- `VenomCrashGuard.install(this)` MUST remain on **Line 1 of `VenomApplication.onCreate()`**.
- `CrashDisplayActivity` MUST remain registered in `AndroidManifest.xml` with `android:process=":crash"` and ZERO Compose/ViewModel dependencies so any uncaught exception displays on screen with a **Copy Error** button instead of silently closing.

---

## 3. Release APK R8 / ProGuard Guardrails

Whenever a new package with `@Serializable` data classes, encrypted stores, or reflection-accessed workers is added, add its `-keep` rule to `app/proguard-rules.pro`. Never remove the existing `-keep` rules for:
- `com.venomai.free.data.model.**`, `data.remote.**`, `data.contacts.**`, `data.chat.**`
- `com.venomai.free.whatsapp.**`, `security.**`, `taskagent.**`, `terminal.**`, `modes.**`, `rules.**`, `media.**`, `comms.**`, `applock.**`, `auth.**`, `secret.**`, `triggers.**`, `voiceguardian.**`, `imagegen.**`, `brain.**`
- `androidx.security.crypto.**`, `com.google.crypto.tink.**`, `com.sun.jna.**`, `org.vosk.**`, `ai.onnxruntime.**`

---

## 4. Gemini API Key Verification Rules (`AIza...` vs `AQ....`)

### Why `GEMINI validation failed (HTTP 404)` happened
- **Google AI Studio keys (`AIza...`)** support `GET https://generativelanguage.googleapis.com/v1beta/models?pageSize=1&key=...`.
- **Vertex AI Express Mode keys (`AQ....`)** do **NOT** support `GET https://aiplatform.googleapis.com/v1/publishers/google/models` — that endpoint always returns **HTTP 404**.

### Permanent Rule (`ApiKeyVerificationService.kt`)
- **ZERO hardcoded model IDs**: Never hardcode any model name in key verification. Always use model-agnostic `/models?pageSize=1` discovery and/or the caller's dynamic `modelId` (`:countTokens`).
- URL-encode both the API key and dynamic `modelId` before placing them in URLs.
- **Dual-Host `AQ.` Rule**: Google issues `AQ.` keys for BOTH Google AI Studio and Vertex AI Express Mode. Always test Google AI Studio (`GET /v1beta/models?pageSize=1` via query param and `x-goog-api-key` header) FIRST, and NEVER abort early on HTTP 400/401/403/404 while Vertex AI Express fallbacks remain. Always surface Google's actual `error.message` if all hosts fail.
- For `AIza` keys: validate via model-agnostic `GET $effectiveBase/models?pageSize=1&key=...`, falling back to dynamic `<dynamicModelId>:countTokens` on HTTP 404.
- Surface clear error messages on `HTTP 400 API_KEY_INVALID`, `HTTP 401`, and `HTTP 403`.

---

## 5. Build & CI Guardrails
- **NEVER import `androidx.compose.material.icons.*`** (not in `app/build.gradle.kts`). Use custom `R.drawable.*` vector icons or clean Unicode/Canvas badges.
- **Keep all 67 Live tool declarations** intact in `GeminiLiveClient.buildAllToolsJsonArray()` so `YouTubeIntegrationTest` and `AppToolRegistryTest` pass.
- **Keep `EntitlementSecurityTest` passing** (`validateFormat` and `verifyLive` contracts).
