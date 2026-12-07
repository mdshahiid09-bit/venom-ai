# FIREBASE_RTDB_SCHEMA.md — Venom AI (`venom-ai-pro`)

> **Plan:** Firebase **Spark Free (₹0)** ONLY.  
> **Database URL:** `https://venom-ai-pro-default-rtdb.asia-southeast1.firebasedatabase.app`  
> **Package ID:** `com.venomai.free`  
> **Services Enabled:** Firebase Realtime Database (RTDB) + Privacy-Conscious Firebase Analytics ONLY.  
> **Services Explicitly NOT Used:** Firebase Storage, Firebase Auth in Venom AI user app (including Anonymous Auth), Cloud Functions, Blaze auto-upgrade.

---

## 1. RTDB Path Schema (`schemaVersion = 1`)

| Path | User App Access | Admin Panel Access | Purpose |
| :--- | :---: | :---: | :--- |
| `/public/app_config` | Read-Only | Read / Write (Admin UID) | Non-sensitive published app config (`schemaVersion`, optional display metadata, `updatedAtMs`). |
| `/public/plans` | Read-Only | Read / Write (Admin UID) | Published `FREE`, `PRO`, `MAX` plan catalog (names, prices, benefits, availability, limits). |
| `/public/announcements` | Read-Only | Read / Write (Admin UID) | Active public announcements & safe links. |
| `/public/maintenance` | Read-Only (1 lightweight listener) | Read / Write (Admin UID) | Maintenance banner state (`enabled`, `title`, `message`, `scheduledWindow`). |
| `/public/version_policy` | Read-Only | Read / Write (Admin UID) | Minimum/latest version metadata (`minVersionCode`, `minVersionName`, `forceUpdate`). |
| `/public/feature_flags` | Read-Only | Read / Write (Admin UID) | Non-sensitive remote feature toggles. |
| `/public/support` | Read-Only | Read / Write (Admin UID) | Configured WhatsApp/Telegram/email support links. |
| `/licenses_public_status/$keyId` | Read-Only per exact `$keyId` (parent list **DENIED**) | Read / Write (Admin UID) | Scoped Part 4 license status lookup (`plan`, `status`, `isEvaluation`, `expiresAtMs`, `maxDevices`, `entitlements`). |
| `/admin_allowlist/$uid` | **DENIED** | Read-Only for listed UIDs (seed via Firebase Console) | Authorized owner/admin Firebase UID allowlist. |
| `/admin_records` | **DENIED** | Read / Write (Admin UID) | Owner-managed records (never exposed to Venom AI user app). |
| `/admin_audit_logs` | **DENIED** | Read / Write (Admin UID) | Immutable audit history for admin operations. |

---

## 2. Spark Free Quota-Conscious Design

- **Controlled Refresh Cooldown:** `FirebaseRtdbRepository` enforces `MIN_REFRESH_INTERVAL_MS = 60_000L` (60 seconds) via `SparkRefreshLimiter` so rapid screen changes never spam RTDB reads.
- **Single Startup Read + Local Offline Cache:** `/public` is fetched once with `addListenerForSingleValueEvent` and cached locally in private `SharedPreferences` (`venom_rtdb_cache`). Offline startup uses the cached snapshot immediately without blocking.
- **Minimal Listener Footprint:** Only `/public/maintenance` attaches a lightweight `ValueEventListener`, which is explicitly detached in `VenomViewModel.onCleared()` via `rtdbRepository.detachListeners()`.
- **No Capacity Over-Promises:** Spark Free has fixed monthly download and simultaneous-connection quotas; heavy traffic beyond Spark limits would require explicit owner approval before any plan change.

---

## 3. Honest Security Limitations (Spark-Only + No End-User Auth)

1. **No Server-Side Enforcement:** Because Venom AI uses Spark Free with **zero end-user Firebase Auth** and **zero Cloud Functions**, RTDB Security Rules can enforce public-read vs. admin-UID-only writes, and can prevent enumerating `/licenses_public_status`, **but cannot verify a client device cryptographically on the server**.
2. **Client-Side Checks Are Best-Effort:** Any future Part 4 device-binding or entitlement check in the client APK is best-effort deterrence, **not** 100% tamper-proof or fraud-proof against a reverse-engineered/modified APK.
3. **Zero Admin Secrets in APK:** No admin credentials, service-account keys, or privileged write tokens are ever embedded in `com.venomai.free`.
4. **Manual Rules Deployment Required:** `firebase/database.rules.json` is provided in the repository and must be published in **Firebase Console → Realtime Database → Rules** by the owner (production rules are NOT live-tested from the local sandbox).
