# Venom AI v1.0.192 (Build 193) — 100% Built-In Zero-Termux Linux Engine & Auth Fix

- **Root Cause Fix #1 — Full POSIX Symlinks & Hardlinks in RootFS Extractor (`VenomLinuxEnvManager.kt`)**: Added `Os.symlink` (`'2'`), `Os.link` (`'1'`), and GNU LongName (`'L'`/`'K'`) support so Debian Bookworm ARM64 `/bin`, `/lib`, `node`, `libc`, and `ld-linux-aarch64` extract 100% intact.
- **Root Cause Fix #2 — Android 10–15 PRoot Execution & DNS (`VenomBridgeService.kt`)**: Added `PROOT_NO_SECCOMP=1`, `PROOT_LOADER` (`libproot_loader.so`), `--link2symlink`, `/etc/resolv.conf` (`8.8.8.8`/`1.1.1.1`), `SSH_CONNECTION=1` (headless Google OAuth code flow without GNOME Keyring), SSL certs, and live `engineLogs` stdout/stderr diagnostics.
- **Root Cause Fix #3 — Pre-Installed Antigravity CLI (`agy`) in RootFS (`build-linux-rootfs.yml`)**: Automatically installs `agy` CLI (`https://antigravity.google/cli/install.sh`) inside `venom-linux-arm64.tar.gz`.
- **100% Zero-Termux Clean UI**: Removed all local Termux bridge commands/URL clutter from Tasks Tab & Settings, auto-starts Built-In Linux Engine on launch, added Live Engine Diagnostics Log box, and fixed `ActionPill` button contrast.
