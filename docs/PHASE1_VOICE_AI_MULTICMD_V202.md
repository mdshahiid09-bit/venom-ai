# Venom AI v1.0.202 (Build 203) — Phase 1: Voices, Girlfriend Mode, Rules, Music, Owner Voice, Multi-Command Chaining & Identity Shield

## 1. All 30 Official Gemini Live Voices (Male & Female)
- **File:** `app/src/main/java/com/venomai/free/data/model/VoiceCatalog.kt`
- **Male Pool (16):** `Fenrir`, `Charon`, `Puck`, `Orus`, `Achird`, `Algenib`, `Algieba`, `Alnilam`, `Enceladus`, `Iapetus`, `Rasalgethi`, `Sadachbia`, `Sadaltager`, `Schedar`, `Umbriel`, `Zubenelgenubi`.
- **Female Pool (14):** `Aoede`, `Kore`, `Leda`, `Zephyr`, `Achernar`, `Autonoe`, `Callirrhoe`, `Despina`, `Erinome`, `Gacrux`, `Laomedeia`, `Pulcherrima`, `Sulafat`, `Vindemiatrix`.
- **Girlfriend Mode Enforcement:** Strictly restricted to the 14 verified Female voices (`VoiceCatalog.girlfriendVoices`).

## 2. Girlfriend Mode Upgrade (5 Human-Like Personas)
- **File:** `app/src/main/java/com/venomai/free/data/model/GirlfriendModeConfig.kt`
- **5 Distinct Personas:**
  1. `Sweet & Caring`
  2. `Nakhreli & Playful`
  3. `Flirty & Romantic`
  4. `Dramatic & Possessive`
  5. `Chill Bestie-GF`
- **Hyper-Natural Spoken Prosody:** Natural Hinglish/Hindi/English vocal cues (`hmm`, `ooh`, `aww`, `uff`, `hatt`, `chal`, `oh`, soft laughs/sighs), real emotions, cute *nakhre* and playful *gussa* when appropriate, and zero robotic AI disclaimers.

## 3. Mode & Voices Real Implementation
- **Files:** `app/src/main/java/com/venomai/free/modes/VenomModeModels.kt`, `app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt`
- Replaced invalid model ID `"gemini-3.8-live-extended-thinking"` with real `"gemini-2.5-flash-native-audio-preview-12-2025"` across presets so every mode connects cleanly and reconnects live immediately on selection.
- Added distinct TTS preview pitch/rate tuning for all 30 voices in `VoicePreviewPlayer`.

## 4. Venom Rules Top-Priority Memory & Instant Sync
- **Files:** `app/src/main/java/com/venomai/free/rules/VenomRulesEngine.kt`, `app/src/main/java/com/venomai/free/brain/SystemPromptEngine.kt`, `app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt`
- Fixed critical prompt-injection gate in `SystemPromptEngine.kt` so ALL users (not just Admin) receive `buildCombinedAiContext()` (Venom Rules, Music & YouTube, Mode & Voices, Favourite Contacts).
- Promoted `venomRulesStore.buildPromptBlock()` to **Priority #1** in `buildCombinedAiContext()` and auto-reconnects active Gemini Live sessions immediately on `addVenomRule`, `toggleVenomRule`, `deleteVenomRule`, and voice-captured rules.

## 5. Music & YouTube Favourite Songs + Strict Selected App Rule
- **Files:** `app/src/main/java/com/venomai/free/media/MusicYouTubeEngine.kt`, `app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt`
- Added `MusicYouTubeStore.buildAiContextBlock(context)` injecting the saved Favourite Song, Selected Default Music App (`YT Music`, `Spotify`, `YouTube`), and live app-install status into AI context.
- Removed silent web browser fallback in `MusicPlayerLauncher.playSong()` — if the selected app is not installed, Venom strictly refuses and clearly tells the user (both via Snackbar and Live voice).
- Expanded `MusicVoiceTriggerParser.FAV_SONG_REGEX` for natural Hinglish/Hindi/English favourite song voice commands.

## 6. Owner Voice ID Fix (Balanced Auto-Calibrated)
- **Files:** `OwnerVoiceModels.kt`, `SpeakerEmbeddingEngine.kt`, `VoiceGateStateMachine.kt`
- Recalibrated thresholds: `BALANCED = 0.54f` (new default), `HIGH = 0.64f`, `ULTRA_STRICT = 0.74f`, with `effectiveThreshold` clamp lowered from `0.65f..0.92f` to `0.45f..0.80f`.
- Upgraded scoring to `max(bestSentenceSim, centroidSim)` + `+0.06f` F0 pitch-match bonus within ±45 Hz + softer far-field SNR floor.
- Upgraded `VoiceGateStateMachine` with 50% sliding overlap retention on onset miss and `120ms` reject cooldown so enrolled owner speech is never dropped.

## 7. Multi-Command Chaining (100% Honest Execution)
- **Files:** `AIToolOrchestrator.kt`, `SystemPromptEngine.kt`
- Preserves exact user-requested sequential order (no longer reorders `launchTools` after device controls).
- Raised `MAX_TOOLS_PER_TURN` from `6` to `20` and enabled intentional repeatable toggle/screen tools in chains.
- Added **1 automatic retry** (350ms backoff) on failed/timed-out steps; if still failed, records honest failure and continues remaining independent steps.
- Enforces **separate confirmation before EACH sensitive step** (WhatsApp send, delete for everyone, call, email, file delete) and **1 crisp, 100% truthful final report** with zero fake claims.

## 8. Strict Brand & Model Identity Shield
- **Files:** `SystemPromptEngine.kt`, `app/src/main/assets/venom_agy_bridge.mjs`
- Across Live Voice, Text Chat, and Tasks tab: identifies exclusively as **Venom AI** created by **Venom AI Team (by Shahid)**, never reveals Gemini/Google/Antigravity model identities, and smoothly deflects model-probing questions.
