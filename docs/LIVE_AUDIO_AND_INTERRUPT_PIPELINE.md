# Venom AI — Production Live Audio Playback & Voice Interrupt (Barge-In) Pipeline

## Root Causes Fixed (`v1.0.162`)

### 1. Transcript Visible, Zero Voice Audio ("Bol Nahi Paati Hai")
1. **Stale Barge-In Drop Gate Blocking New Responses**: After a local barge-in, `bargeInHoldUntilMs` previously held for `1600ms` and `ResponsePlaybackController` did not clear the barge-in gate when a brand-new `responseId` started. Fast Gemini Live replies (<1.6s) had their `outputTranscription` rendered on screen while every PCM audio chunk was silently dropped by `enqueueOutputPcm()`.
2. **AudioTrack Play-State & Thread-Race Bug**: `flushPlayback()` called `pause() -> flush() -> play()` from the capture/UI thread concurrently with `AudioTrack.write(..., WRITE_BLOCKING)` on the playback thread. On Android OEM HALs (Xiaomi, Realme, OnePlus, Samsung), this race can leave `AudioTrack` stuck in `PLAYSTATE_PAUSED` or `ERROR_DEAD_OBJECT`, causing all subsequent writes to produce silence forever.
3. **Unrotated `activeResponseId` After Local Interrupt**: Cancelling a response locally finalized its `responseId` in `ResponsePlaybackController`, while `GeminiLiveClient` kept emitting chunks under the old ID until an explicit server `interrupted` or `turnComplete` arrived.

### 2. Voice Interrupt (Barge-In) Bugs
1. **Post-Barge-In Silence Stall**: During `isInBargeInHold`, the capture loop previously streamed raw silence unconditionally for the entire `1600ms` window without firing `onSpeechTurnEnded()` (`sendAudioStreamEnd()`), delaying Gemini's next reply.
2. **Loudspeaker False Self-Interrupt**: When hardware `AcousticEchoCanceler` was unavailable on a device, loud speaker output could trigger false barge-in interrupts.

## Production Guarantees (`v1.0.162`)
- **Auto-Clear Gate on New Response (`ResponsePlaybackController.kt`)**: Starting any new non-finalized `responseId` immediately calls `clearBargeInGate()` before enqueueing PCM audio.
- **Self-Healing Synchronized `AudioTrack` (`LiveAudioEngine.kt`)**:
  - 200ms smooth jitter buffer (`(minPlayBuf * 2).coerceAtLeast(9600)` at 24kHz 16-bit mono).
  - Writes in 40ms sub-chunks (`1920` bytes) under `audioTrackLock` so `flushPlayback()` interrupts within `<40ms` without racing `WRITE_BLOCKING`.
  - Automatically verifies `track.playState == AudioTrack.PLAYSTATE_PLAYING` before every write and automatically rebuilds `AudioTrack` on `ERROR_DEAD_OBJECT` or negative write errors.
- **Responsive Barge-In & Adaptive Echo-Ratio Guard (`LiveAudioEngine.kt`)**:
  - `BARGE_IN_DROP_HOLD_MS` tuned to `650ms` (with instant clear on new response or 320ms post-speech silence).
  - End-of-speech detection runs cleanly during barge-in hold so `sendAudioStreamEnd()` triggers immediate AI responses.
  - Tracks live speaker output RMS (`lastOutputRms`) and enforces an echo-ratio floor when hardware AEC is unavailable.
- **Local Interrupt Coordination (`GeminiLiveClient.kt` + `VenomViewModel.kt`)**:
  - `liveClient.notifyLocalInterrupt()` coordinates response ID rotation cleanly on local barge-in, voice stop-word, and manual tap interrupt.
