# Venom Ai — Release v1.0.119 (Build 120)

## What's Fixed — 100% Built-In Offline Vosk Wake Word (`Hey Venom`)
- **Single-Archive Built-In Model Bundling (`assets/vosk-model-small-en-in-0.4.zip`)**:
  - Updated GitHub Actions CI to bundle the verified official `vosk-model-small-en-in-0.4.zip` uncompressed (`noCompress += "zip"`) directly into APK assets and assert its presence inside the signed Release APK before publishing.
  - Upgraded `VoskModelManager` to stream-extract the built-in asset ZIP directly into app internal storage via `ZipInputStream` on first launch (eliminating `AssetManager.list()` empty-directory extraction failures) and report real diagnostic status instead of falling back to an outdated manual-import message.
- **Zero-Setup End-User Experience**:
  - Users no longer need to download or import any ZIP/folder — `"Hey Venom"` offline wake word works immediately out of the box after installing the APK.
