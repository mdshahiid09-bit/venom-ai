## What's New in Venom Ai v1.0.35

### Advanced Voice Activity Detection & False Interruption Fix
- **Real-Time DSP VAD (`AdvancedVoiceActivityDetector.kt`):** Adaptive EMA ambient noise floor, 300–3400 Hz voice-band energy ratio, zero-crossing rate (ZCR), and crest-factor transient impulse rejection prevent coughs, sneezes, fan noise, TV/music, and mic bumps from causing false interruptions or false transcripts.
- **Smart Sustained Barge-In Confirmation:** Requires 160ms (4 consecutive frames) of high-confidence voiced speech to interrupt AI playback while keeping a 120ms pre-speech ring buffer so `"Stop"`, `"Ruko"`, and `"Wait, ek minute"` trigger promptly without clipping.
- **Session & Turn ID Event Validation:** `GeminiLiveClient` validates every WebSocket event against `activeSessionId` and `currentTurnId`, eliminating stale audio chunks, stale transcripts, and duplicate interruption glitches across reconnects.
- **Synchronized Voice States:** Added `INTERRUPTED` and `RECONNECTING` states across the Orb, Waveform, Bottom Bar, and ViewModel with strict mic/mute synchronization.
