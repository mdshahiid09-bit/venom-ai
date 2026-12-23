# Venom Ai — MAX-STRICT Zero-Tamper Lock & Expansion Guide

This repository enforces a **6-layer zero-tamper lock (`LOCKED_MANIFEST.json`)** across **11 protected zones** (tools, Firebase/RTDB contracts, licensing/security, female voice & Hinglish lock, Exact Location, JARVIS HUD V5, Deep Phone Scan, Accessibility Control, Wake Word, Thermal Cooling UI, and docs/contracts) so verified features cannot be silently broken.

## 1. Protection Layers
1. **SHA-256 Hash Lock (`LOCKED_MANIFEST.json`)**: Exact byte-for-byte SHA-256 fingerprint for every locked file.
2. **Hard-Locked Directories (0% edits)**: `whatsapp/`, `whatsapp-bridge/`, `admin-panel-whatsapp/`.
3. **Local Termux Pre-Push Hook (`.githooks/pre-push`)**: Blocks tampered pushes locally in `<1s` (`git config core.hooksPath .githooks`).
4. **Fast CI Guard (`.github/workflows/locked-manifest-guard.yml`)**: Runs `scripts/check_locked_manifest.py --strict --ci` on every push & PR.
5. **Gradle APK Gate (`LockedManifestIntegrityTest.kt`)**: Runs inside `./gradlew testDebugUnitTest` so tampered code can never produce an APK.
6. **Core Invariants**: `VenomViewModel.kt < 4,000` lines, valid `docs/rtdb_contract.json`, 14 female-only voices (`Aoede` default).

## 2. How to Safely Upgrade a Locked Zone (Authorized Workflow)
1. Edit ONLY the intended zone (e.g., `exact_location`).
2. Re-hash **only** that zone:
   ```bash
   python3 scripts/generate_locked_manifest.py --relock exact_location
   ```
3. Verify all other zones remain 100% untouched:
   ```bash
   python3 scripts/check_locked_manifest.py --strict
   ```
4. Include the explicit unlock tag in your commit message:
   ```bash
   git commit -m "feat(location): authorized upgrade [unlock:exact_location]"
   ```

## 3. 6 Golden Rules for Zero-Breakage Expansion (Mandatory for All PRs & Agy)
1. **Additive-Only Rule**: Create new isolated `.kt`/`.ts` files per feature/tool rather than stuffing code into working screens or `VenomViewModel.kt` (`< 4,000` lines).
2. **Firebase RTDB Backward Compatibility**: Always add new keys with safe defaults; never rename, delete, or change types of live RTDB keys. Sync `docs/rtdb_contract.json` first.
3. **1 PR = 1 Feature / 1 Tool**: Keep PRs focused and atomic for instant verification and clean rollback.
4. **Lock System Discipline**: Never touch locked zones without `[unlock:<zone_id>]` + `--relock <zone_id>`.
5. **Safe UI Placement & Theme**: Put new sections inside **Venom Lab** or dedicated full-screen routes; clean English UI, Obsidian theme, Vector Drawables (XML/SVG) only, zero emojis.
6. **Unit Test + Backup**: Add a focused JVM unit test for every new feature so it stays permanently locked; keep clean backups in `/storage/emulated/0/AVENOM BACKUP/`.

## 4. 4 Mandatory Release & CI Rules
1. Confirm the previous passed branch is merged into `main` before branching.
2. Always regex-bump and print-verify `versionCode` and `versionName` in `app/build.gradle.kts`.
3. Always trigger CI by exact name: `gh workflow run "Venom Ai Android Build & Release" --ref <branch>` (never `.[0]`).
4. Always run `rm -f "/storage/emulated/0/AAVENOM DEBUG/VenomAi-debug.apk"` before `gh run download`.
