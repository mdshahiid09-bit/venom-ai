# Owner Voice ID — Root Cause Diagnosis (`v1.0.70`)

> **Post-Audit Status (`v1.0.207` Repair):** Historical `v1.0.70` MFCC findings below were reconciled with `VoiceGuardianEngine` (Silero VAD + TitaNet ONNX + MFCC fallback). In the `v1.0.207` audit repair, `VoiceGuardianEngine` was hardened to fail closed when neural extraction fails (removed `isOwner = true` bypass), `VoiceGuardianMath.MIN_LIVE_VERIFY_DURATION_MS` (`150ms`) was enabled for `LiveAudioEngine`'s 480ms/200ms real-time gates, `VoiceGateStateMachine` unvoiced tolerance buffer overflow was fixed, and `< API 31` Bluetooth SCO + `AudioDeviceCallback` hot-swap routing was added.

## Executive Summary
Owner Voice ID (`com.venomai.free`, `v1.0.70`) suffers from two production symptoms:
1. **Valid owner speech is dropped (`Owner match fail` / `45 NON-OWNER BLOCKED`) or fails to produce a reply after acceptance.**
2. **Live match scores are inconsistent with selected thresholds (`0.72 / 0.80 / 0.86`), and the UI's `qualityScorePercent` badge (`84%`) is easily confused with a live verification score.**

---

## Detailed Findings (File & Line References)

### a) Timing Mismatch (Live Onset Window vs. Enrollment Duration)
- **Live onset window:** `LiveAudioEngine.kt` (`OWNER_VERIFY_WINDOW_FRAMES = 8` @ 40 ms chunks = **320 ms**, with 3-frame `120 ms` slide on borderline scores, lines 441–460 and 748–753).
- **Enrollment segment duration:** `SpeakerEmbeddingEngine.kt` (`analyzeEnrollmentSample`, line 80) requires `durationSec >= 1.15f` (~**1.5–3.5 s** per sentence across 10 sentences), averaged into a single 56-dim centroid (`mergeEmbeddings`, lines 314–332).
- **Impact:** A 320 ms single-syllable onset contains only ~30 frames (`16 kHz / 10 ms hop`), dominated by whichever phoneme starts the utterance (e.g., `"Hey"`, `"Sun"`, `"Ka"`), whereas the 10-sentence centroid averages 10 full sentences (~20–30 s total). Comparing a 320 ms single-phoneme MFCC mean against a 10-sentence global centroid causes large variance in raw cosine similarity.

### b) Score Path & Score Integrity
1. **Enrollment Quality (`qualityScorePercent`, e.g., `84%`):** Computed in `SpeakerEmbeddingEngine.analyzeEnrollmentSample` (lines 160–164) from SNR (`40%`), voiced ratio (`35%`), clipping penalty, and impulse penalty. Stored in `OwnerVoiceProfile.qualityScorePercent` (`OwnerVoiceModels.kt:42`) and rendered in `OwnerVoiceIdScreen.kt:671` as just `"${owner.qualityScorePercent}%"` without labelling it `"Enrollment Quality"`. Users mistake `84%` for a live voice match score.
2. **Live Verification Score (`verifyWindow`, lines 253–285):**
   - Computes `rawCosine = cosineSimilarity(candidateEmbedding, owner.embedding)` (line 256).
   - **Mutates score with non-linear heuristics** (lines 259–268): adds `+0.20f * (1 - relPitchDiff / 0.22f)` when `relPitchDiff <= 0.22f`, subtracts `(relPitchDiff - 0.28f) * 0.75f` when `> 0.28f`, or adds `+0.12f` when pitch is `0`.
   - Applies threshold modifiers (`effectiveThreshold = strictness.threshold + aiSpeakBoost(0.04) - btOffset(0.03)`, clamped `0.65f..0.92f`, lines 274–276).
   - `Live Voice Test` (`OwnerVoiceIdScreen.kt:717–725`) calls `verifyWindow` on the **entire** recorded clip (`~2–3s`) rather than the `320 ms` live gate window, AND passes `isBluetoothMic = false` and `roomNoiseFloor` from setup instead of live VAD noise floor. Result: Test Voice passes (`~88%`) while the live gate drops the owner on a `320 ms` onset.

### c) Front-End Consistency (Enrollment vs. Live Capture)
- **Sample rate:** Both use `16,000 Hz`, 16-bit mono PCM (`OwnerVoiceEnrollmentRecorder.kt:405`, `LiveAudioEngine.kt:737`).
- **AudioSource & Hardware Effects:** `LiveAudioEngine.kt` configures `AudioManager.MODE_IN_COMMUNICATION`, `AcousticEchoCanceler`, `NoiseSuppressor`, `AutomaticGainControl` (if `micGainBoostEnabled`), AND `applySoftMicGain(1.24f)` (lines 89–144, 195, 293). `OwnerVoiceEnrollmentRecorder.kt` uses `VOICE_COMMUNICATION` + `NoiseSuppressor` (lines 105–128) **without** `MODE_IN_COMMUNICATION`, `AEC`, `AGC`, or `1.24f` soft gain.
- **Gain Normalization:** Both `analyzeEnrollmentSample` (lines 125–130) and `verifyWindow` (lines 226–231) apply `normGain` when `peakAbs in 0.02f..0.45f`.
- **RMS Scale:** `AdvancedVoiceActivityDetector.kt:157` normalizes RMS by `/ 8000f`, whereas `SpeakerEmbeddingEngine` and `OwnerVoiceEnrollmentRecorder` normalize by `/ 32768f`. `LiveAudioEngine.kt:637` rescales VAD's `ambientFloor * (8000f / 32768f)` before calling `verifyWindow`, which fixes the 4x mismatch, though `LiveAudioEngine.kt:651` (`maybeAutoAdaptOwner`) calls `extractEmbedding` on raw un-normalized `ownerVerifyBuffer` without `normGain`.
- **Pre-emphasis & Centering:** Both share `extractEmbeddingFromFloat` (`0.97f` pre-emphasis, 512-FFT, 26 Mel bands, `MFCC[1..16]` mean-centered & L2-normalized, lines 387–540).

### d) Gate State Machine & Valid-Speech Drops
In `LiveAudioEngine.kt:375–520`:
1. **Unvoiced / Low-Voicing Rejection (`LiveAudioEngine.kt:387`):** `isVoiceOrLoud` when `ownerGateActive && !utteranceOwnerVerified` requires `analysis.isSpeechCandidate && analysis.isVoicedSpeech`. If frame 1–2 are unvoiced consonants (`"s"`, `"h"`, `"k"`), `isVoiceOrLoud` is `false`, entering the `else` branch (line 510) which **clears `ownerVerifyBuffer`** before enough voiced frames accumulate.
2. **Blanket `900 ms` Reject Cooldown (`LiveAudioEngine.kt:438, 753`):** Once a single onset fails (e.g., breathy `"Hey"` or cough nearby), `lastVerifyRejectAtMs = now` blocks **all** subsequent owner speech for `900 ms`, silently sending `silenceChunk` and discarding the start of the owner's actual command.
3. **Barge-In Hold (`BARGE_IN_DROP_HOLD_MS = 1600L`, line 743):** When barge-in triggers, `bargeInHoldUntilMs` is set for `1.6 s`, dropping any residual server audio packets until `onInterrupted` / `clearBargeInGate` arrives.

### e) Reply Path After an Accepted Utterance
In `VenomViewModel.kt`:
1. `LiveAudioEngine` calls `onPcmCaptured(chunk)` -> `liveClient.sendAudioChunk(chunk)` (`VenomViewModel.kt:386`, `GeminiLiveClient.kt:565`).
2. `GeminiLiveClient.sendAudioChunk` returns `false` silently if WebSocket is not ready or `setupComplete` is false, and `VenomViewModel.kt:386–391` does not log or surface drops when `sent == false`.
3. **Lack of Request-ID Correlation:** Neither `LiveAudioEngine` acceptance (`utteranceOwnerVerified = true`), `GeminiLiveClient.sendAudioChunk`, `onInputTranscription`, `onTurnComplete`, nor `ResponsePlaybackController` logs a unified `turnRequestId`, making it impossible to trace in logcat whether an accepted owner utterance was dropped by WebSocket state, Gemini server VAD, or `bargeInHoldUntilMs`.
4. **Stop-Word False Trigger:** `onInputTranscription` (`VenomViewModel.kt:152`) cancels playback on stop-words (`"stop"`, `"ruko"`, etc.), and `onTurnComplete` (`VenomViewModel.kt:303`) transitions UI state only for specific `connectionState` values.

### f) Mic Ownership & Contention
- `SpeechRecognizer` in `OwnerVoiceEnrollmentRecorder.kt:264–335` uses `EXTRA_AUDIO_SOURCE` (`ParcelFileDescriptor` pipe on Android 13+) **after** `AudioRecord` stops—so there is **no** concurrent mic contention during enrollment.
- `VenomViewModel.pauseLiveMicForVoiceEnrollment()` (`VenomViewModel.kt:1787`) stops any active `LiveAudioEngine` session before opening `OwnerVoiceEnrollmentRecorder`, preventing `AudioRecord` contention.
- There is no separate wake-word engine holding the mic concurrently.

---

## Ranked Root Causes (by Evidence)
1. **[Rank 1 — Window & Representation Mismatch + Score Mutation]** Comparing a `320 ms` onset against a single 10-sentence global centroid with non-linear `+0.20 / -0.75x` pitch hacks causes inconsistent scores (`Balanced 0.72` rejecting owner while Test Voice passes on full clips).
   - *Confirming evidence:* Unit tests measuring `320–480 ms` vs `2.0 s` raw cosine similarity across single centroid vs per-sentence max/top-k embeddings.
2. **[Rank 2 — Gate State Machine Drops (`ownerVerifyBuffer.clear()` + `900 ms` Cooldown)]** Unvoiced consonants at speech start clear `ownerVerifyBuffer` (line 510), and a single failed check imposes a `900 ms` blackout (line 438) that swallows the owner's real command.
   - *Confirming evidence:* Gate state-machine unit test feeding unvoiced onset + voiced speech or reject followed by valid speech within `400 ms`.
3. **[Rank 3 — Live Voice Test Path Divergence]** `OwnerVoiceIdScreen.kt:717` tests a full ~2s buffer with static `roomNoiseFloor` instead of the live gate's `verifyWindow` chunking/windowing logic.
   - *Confirming evidence:* Shared verifier entry-point test ensuring Live Voice Test and `LiveAudioEngine` call the exact same `verifyUtterance` function.
4. **[Rank 4 — Reply Path Observability & `qualityScorePercent` UI Confusion]** Missing `requestId` correlation logs from accepted utterance -> Gemini -> playback, and unlabelled `"84%"` badge on owner cards.
   - *Confirming evidence:* Logcat trace with `[VOICE_TURN:<requestId>]` tags across `LiveAudioEngine`, `VenomViewModel`, `GeminiLiveClient`, and `ResponsePlaybackController`.

---

## Phase 2 Design Decisions
1. **Window Alignment (Option b + Buffered Onset Accumulation):**
   - Store **all 10 per-sentence enrollment embeddings** (`sentenceEmbeddings: List<List<Float>>`) inside `OwnerVoiceProfile` alongside the centroid. During verification, score against the **top-2 mean / max similarity** across enrolled sentence templates (falling back to centroid for legacy profiles).
   - Accumulate `12` frames (`480 ms` of speech, tolerating up to `3` unvoiced consonant frames inside an active onset without clearing `ownerVerifyBuffer`!) while buffering `idlePreBuffer` (`10` frames = `400 ms`) so **zero words are lost**.
2. **Score Integrity:** Single pure-cosine scoring function `verifyWindow(...)` with **no** `+0.20` additive bonus and **no** `-0.75x` penalty; the exact `similarity` returned is used for both the threshold check and the UI display.
3. **Embedding Version & Re-Enroll Guard:** Add `embeddingVersion = 2` and `featureConfig = "mfcc16_centered_v2"` to `OwnerVoiceProfile`. Profiles with `embeddingVersion < CURRENT_EMBEDDING_VERSION` are flagged **"Re-enroll required"** in the UI and safely bypassed/warned rather than silently mismatching.
4. **Optional TFLite Speaker Model Proposal (NOT Bundled Yet):**
   - Hand-made 56-dim MFCC+pitch embeddings are lightweight (`0 MB` APK impact) and fast (`<10 ms`), but have lower speaker separability under heavy background babble than neural x-vector / ECAPA-TDNN models.
   - **Proposal (awaiting user approval before adding):** Bundle a compact quantized TFLite speaker-embedding model (e.g., `Wespeaker ResNet34-LM` / `ECAPA-TDNN int8`, **~6–10 MB APK size increase**, **Apache-2.0 licence**, verified via **SHA-256 model hash + version check**). Not bundled in `v1.0.71` per instruction.
