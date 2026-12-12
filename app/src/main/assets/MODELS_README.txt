VENOM AI — VOICE GUARDIAN OFFLINE ONNX MODELS
=============================================

Voice Guardian runs 100% free and offline on-device using ONNX Runtime Android
(`com.microsoft.onnxruntime:onnxruntime-android:1.22.0`, MIT License) with
official pre-trained open-source models from `k2-fsa/sherpa-onnx`:

1. silero_vad.onnx
   - Purpose : Speech / Voice Activity Detection (16kHz mono)
   - License : MIT License
   - Source  : https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx

2. nemo_en_titanet_small.onnx
   - Purpose : Speaker Embedding Extraction (NVIDIA NeMo TitaNet-Small, 192-dim)
   - License : Apache-2.0 License
   - Source  : https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/nemo_en_titanet_small.onnx

HOW MODELS ARE LOADED
---------------------
- Default (Lightweight APK): Users can tap "Download Free ONNX Models" inside
  Owner Mode -> Voice Guardian. Models download once into internal app storage
  (`context.filesDir/voice_guardian/`) and run 100% offline thereafter.
- Fallback: Before models are downloaded, Voice Guardian safely falls back to
  Venom AI's built-in pure-Kotlin offline MFCC speaker verification engine with
  zero crashes.
- Optional Bundled APK: To pre-bundle the `.onnx` files directly into the APK,
  run `./termux_setup_and_publish.sh --bundle-models` in Termux so both files
  are downloaded into `app/src/main/assets/` before building. `ModelAssetManager`
  automatically copies any bundled `.onnx` asset into `filesDir/voice_guardian/`.
