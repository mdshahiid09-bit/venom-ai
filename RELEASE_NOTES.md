## v1.0.147 (Build 148) — Anti-YouTube / Anti-Music Wake Word Fix

- **Hardware Echo Cancellation (AEC) & Noise Suppression**: Replaced raw Vosk `SpeechService` with direct `AudioRecord` (`VOICE_COMMUNICATION` + `AcousticEchoCanceler` + `NoiseSuppressor`) so speaker playback is cancelled before reaching Vosk.
- **Smart Loudspeaker Media Playback Guard**: Automatically pauses wake-word triggers while YouTube, Reels, or music plays on the phone speaker (with a 1.5s echo-tail grace period and instant auto-resume on pause), while keeping wake-word active on wired/Bluetooth headsets with stricter confidence.
- **Distractor-Hardened Grammar & Per-Word Verification**: Added confusable English/Hindi distractors (`hey man`, `heaven`, `seven`, `even`, `hai na`, etc.), strict per-word confidence (`>= 0.70` each word, `>= 0.78` avg), utterance duration bounds (`0.30s–2.20s`), and multi-`[unk]` chatter rejection.
- **Includes v1.0.146 Fixes**: Smart AI provider key auto-detection, Google Gemini `AQ.` Vertex AI Express Mode fallback, and auto-fresh release notes.
