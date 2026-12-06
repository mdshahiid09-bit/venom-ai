## What's New in Venom Ai v1.0.36

### Cough & Sneeze Rejection Upgrade (Vocal Pitch Periodicity DSP)
- **Harmonic Pitch-Periodicity Detector (`AdvancedVoiceActivityDetector.kt`):** Added real-time 80–330 Hz normalized autocorrelation (`voicingScore`) to separate aperiodic coughs, sneezes, and throat clears from periodic human vocal-cord speech.
- **Voiced-Speech Barge-In Gate (`LiveAudioEngine.kt`):** Requires 200ms (5 frames) with at least 3 strongly voiced pitch frames before interrupting AI playback, backed by a 160ms pre-speech ring buffer so `"Stop"`, `"Ruko"`, and `"Wait, ek minute"` still interrupt cleanly without clipping.
