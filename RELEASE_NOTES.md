# Venom AI v1.0.190 (Build 191) — Build Fix + Zero-Termux `libproot.so` Bundler

- **Build Fix**: Fixed `VenomLinuxSandbox.getSandboxRoot(appContext)` reference in `TaskAgentOrchestrator.kt` so Debug, Signed Release APKs, and Unit Tests compile cleanly.
- **Zero-Termux `libproot.so` Auto-Bundling**: Added automatic ARM64 `libproot.so` packaging in `.github/workflows/build-release.yml` + `android:extractNativeLibs="true"` in `AndroidManifest.xml`.
- **ARM64 RootFS Builder Ready**: Enhanced `.github/workflows/build-linux-rootfs.yml` with optional `agy_install_cmd` input to pre-install `agy` CLI inside `venom-linux-arm64.tar.gz`.
- **Includes All v1.0.189 Features**: Real-time NDJSON live AI activity streaming, dedicated Models Studio & Quota Usage pages, rate-limited Task providers removed, 24/7 `VenomBridgeService`, and `docs/ANTIGRAVITY_CODING_ENGINE.md`.
