# Venom AI — Owner Mode Voice Guardian (100% Free & Open Source)

**Version:** `v1.0.166` (Build `167`)  
**Package:** `com.venomai.free.voiceguardian`  
**Cost / Cloud Dependency:** 100% Free, 100% On-Device Offline (Zero paid SDKs, zero voice cloud APIs)

---

## 1. Overview

**Voice Guardian** adds Gemini Voice Match–style on-device speaker verification directly inside Venom AI's existing **Owner Mode (`OwnerVoiceIdScreen`)** section. When enabled with an enrolled owner voiceprint:

- **Owner speaks:** Audio is verified locally on-device and streamed normally to Gemini Live.
- **Anyone else speaks (family, friends, TV, background chatter):** Audio is **silently dropped** before reaching Gemini Live — zero LLM/API calls, zero TTS replies, and zero distracting UI banners.
- **Safe Fallback Guarantee:** If Voice Guardian is OFF, no voice is enrolled, or ONNX models have not been downloaded yet, Venom AI continues working seamlessly without crashing (falling back to Venom AI's built-in pure-Kotlin offline MFCC engine if enrolled without ONNX models).

---

## 2. Audio & Verification Pipeline

```text
Microphone (AudioRecord 16kHz Mono PCM16)
        │
        ▼
[1] PCM16 -> Normalized FloatArray (-1.0f .. 1.0f) + 16kHz Resampler
        │
        ▼
[2] Speech Isolation: Silero VAD ONNX (`silero_vad.onnx`)
        │   (Automatic energy-VAD fallback if ONNX not yet downloaded)
        ▼
[3] Minimum Speech Guard (>= 1,200 ms valid speech required)
        │
        ▼
[4] Speaker Embedding: NVIDIA NeMo TitaNet-Small (`nemo_en_titanet_small.onnx`)
        │   (80-band Log-Mel spectrogram -> L2-normalized embedding)
        │   (Automatic 56-dim MFCC fallback if ONNX not yet downloaded)
        ▼
[5] Cosine Similarity vs. AES-256 Encrypted Owner Centroid Embedding
        │
        ├── score >= threshold ──► ALLOW -> Forward PCM to Gemini Live
        └── score <  threshold ──► SILENT DROP (Zero API / Zero TTS / Zero UI banner)
```

---

## 3. Open-Source Engine, Models & Licenses

| Component | Artifact / Model | License | Role |
| :--- | :--- | :--- | :--- |
| Inference Runtime | `com.microsoft.onnxruntime:onnxruntime-android:1.22.0` | MIT | On-device ONNX inference (16KB page-size aligned) |
| Voice Activity Detection | `silero_vad.onnx` (`k2-fsa/sherpa-onnx` release) | MIT | Isolates clean human speech from silence & background noise |
| Speaker Embedding | `nemo_en_titanet_small.onnx` (NVIDIA NeMo via `k2-fsa/sherpa-onnx`) | Apache-2.0 | High-accuracy speaker embedding on short voice commands |
| Local Storage | AndroidX `EncryptedSharedPreferences` (AES256-GCM / AES256-SIV) | Apache-2.0 | Stores owner centroid embedding locally (excluded from Backup/Export) |

### Official Download URLs
- **Silero VAD:** `https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx`
- **TitaNet-Small:** `https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/nemo_en_titanet_small.onnx`

---

## 4. Enrollment & Strictness Thresholds

### 3-Step Owner Enrollment
1. Open **Menu -> Owner Voice ID -> Voice Guardian**.
2. *(Recommended)* Tap **Download Free ONNX Models** once to fetch `silero_vad.onnx` and `nemo_en_titanet_small.onnx` into `context.filesDir/voice_guardian/`.
3. Tap **Enroll My Voice** and speak 3 clear prompts (>= 1.2s speech each, RMS energy check).
4. Voice Guardian computes L2-normalized embeddings for each sample, averages them into a single **centroid embedding**, L2-normalizes the centroid, and saves it in `EncryptedSharedPreferences`.

### Strictness Levels (Cosine Similarity Threshold)

| Level | Threshold | Recommended Environment |
| :--- | :---: | :--- |
| **Low** | `0.45f` | Noisy rooms, fan/AC background, Bluetooth headsets |
| **Medium** *(Default)* | `0.55f` | Balanced daily home/office use |
| **High** | `0.65f` | Strict anti-imposter lock in shared spaces |

---

## 5. Module Architecture (`com.venomai.free.voiceguardian`)

- `VoiceGuardianMath.kt` — Pure-Kotlin DSP & vector math (PCM16 normalization, 16kHz resampler, L2 normalization, cosine similarity, centroid averaging, 1.2s speech guard, enrollment quality check, 80-band log-Mel spectrogram).
- `VoiceProfileStore.kt` — Hardware-backed `EncryptedSharedPreferences` store for owner embedding, neural flag, toggle state, and strictness level.
- `ModelAssetManager.kt` — Manages `app/src/main/assets/` copy, 1-tap OkHttp streaming download into `filesDir/voice_guardian/`, and `OrtEnvironment`/`OrtSession` lifecycle (`release()`).
- `VoiceGuardianEngine.kt` — Runs Silero VAD + TitaNet-Small ONNX inference with seamless MFCC fallback.
- `VoiceGuardianCard.kt` — Jetpack Compose UI embedded inside `OwnerVoiceIdScreen.kt` (free for all tiers).

---

## 6. Privacy & Backup Safety

- Raw voice recordings are processed in RAM only and immediately discarded after embedding extraction.
- Only the mathematical float vector (embedding) is stored in `EncryptedSharedPreferences`.
- Consistent with Venom AI's Backup & Restore rules (`v1.0.165`), **Voice Guardian voiceprints are never exported** in `.json` backups.

---

## 7. Troubleshooting

- **"Too short / too quiet" during enrollment:** Speak each prompt naturally for at least 1.5–2 seconds in a normal speaking volume.
- **Model download fails on slow network:** Check internet connectivity and tap **Download Free ONNX Models** again; partial `.tmp` files are cleaned automatically and replaced atomically only on full download.
- **Owner occasionally rejected in noisy environments:** Switch strictness from **High (0.65)** to **Medium (0.55)** or **Low (0.45)**, or tap **Re-Enroll Voice** in your typical room environment.
