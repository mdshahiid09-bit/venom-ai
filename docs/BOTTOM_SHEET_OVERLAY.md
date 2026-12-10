# Venom AI — Wake Word Voice Bottom Sheet Overlay System

## 1. Architecture
`WakeWordForegroundService` (Vosk offline `"Hey Venom"` detector) → `VenomOverlayController` (`WindowManager` `TYPE_APPLICATION_OVERLAY` + `ComposeView` + `OverlayLifecycleOwner`) → `OverlayStyleRegistry` (active style renderer) → `OverlaySettingsRepository` (DataStore `Flow`) + `OverlayState` (`StateFlow` bound to `GeminiLiveClient` & `LiveAudioEngine`).

- Never launches `MainActivity` on wake word.
- `ComposeView` hosts its own `LifecycleOwner`, `ViewModelStoreOwner`, and `SavedStateRegistryOwner`.
- `FLAG_NOT_FOCUSABLE` is cleared dynamically **only** when the user activates Keyboard input mode inside the overlay, and restored immediately on exit.
- Respects lock screen (`KeyguardManager.isKeyguardLocked`), screen rotation, dark/light system theme, and safe `removeViewImmediate` teardown without memory or coroutine leaks.

## 2. Overlay States (`OverlayState` sealed class)
- `Listening(transcript, statusText)` — mic active, 60fps amplitude-reactive waveform, `"Listening…"` / `"Speak now…"`.
- `Processing(transcript, statusText)` — `"Thinking…"`, rotating ring animation.
- `Speaking(transcript, replyText, statusText)` — scrollable live-streaming AI reply text while Gemini audio plays; waveform reacts to output amplitude.
- `Executing(actionLabel, statusText)` — e.g. `"Opening YouTube…"`.
- `Error(message, canRetry)` — short error message + working Retry button.
- `Idle` — auto-dismisses after configurable timeout (default `6s` after reply finishes).

## 3. Styles (`OverlayStyleRegistry`)
### Default Style (Free & Paid)
- **`venom_neon` — Venom Neon**: Rounded dark glass card (`32dp`), animated cyan (`#00E5FF`) → blue → green (`#39FF14`) neon border + glow, top drag handle, Venom logo + glow ring, `"Venom AI"` + `"Listening…"` with 3 animated dots, close `(X)` button, multi-ring pulsing mic orb with rotating arc segments, dual-side cyan/green amplitude waveform + fading dots, `"Speak now…"`, rotating hint pill, lower soft wave glow, and 5-button action bar (**Keyboard**, **Cancel**, **Stop**, **Settings**, **Voice Mode**).

### 10 Premium Styles (Paid Plan Only)
1. `cyber_pulse` — **Cyber Pulse**: Red/magenta neon, hexagon mic core, glitch accent text.
2. `glass_frost` — **Glass Frost**: Light frosted glassmorphism, soft pastel orb, translucent card.
3. `matrix_code` — **Matrix Code**: Black + falling green matrix code rain background, monospace terminal typography.
4. `aurora_wave` — **Aurora Wave**: Flowing aurora borealis gradient background with smooth multi-layer sine waves.
5. `holo_orb` — **Holo Orb**: 3D-style holographic sphere with orbital rings that morph with voice amplitude.
6. `minimal_mono` — **Minimal Mono**: Clean monochrome black/white, ultra-thin hairline border, zero glow, compact height.
7. `plasma_fire` — **Plasma Fire**: Orange/yellow reactive fire particles and embers rising with voice amplitude.
8. `galaxy_nebula` — **Galaxy Nebula**: Deep space backdrop, twinkling stars, purple nebula, orbiting particles.
9. `retro_terminal` — **Retro Terminal**: Amber CRT scanlines, phosphor glow, retro terminal framing.
10. `liquid_metal` — **Liquid Metal**: Chrome/silver liquid blob mic that ripples organically with voice.

## 4. Settings Section (`Settings → Voice Overlay`)
- Package: `settings/overlay/VoiceOverlaySettingsScreen.kt`
- Overlay permission status row with `"Grant"` button (`Settings.ACTION_MANAGE_OVERLAY_PERMISSION`).
- Style gallery grid with live animated mini-previews, Free/PRO lock badges + upgrade dialog, selected checkmark, **Preview** button (demo waveform mode), and **Apply** button.
- Per-style customization persisted in DataStore (`OverlaySettingsRepository`): primary/secondary/accent colors, glow intensity, border thickness, corner radius, sheet height (Small/Medium/Large), waveform type (Bars/Line/Dots/Circular), animation speed, background dim on/off, blur on/off, custom hint texts (add/remove), action button visibility toggles, auto-dismiss timeout, open/close sound & haptic on/off, and **Reset to default**.

## 5. Plan Gating Rules
- Uses `PlanEntitlementEngine` as the single source of truth.
- `venom_neon` is unlocked on all plans; all 10 premium styles require PRO or MAX.
- If a Paid user downgrades/expires, active style automatically falls back to `venom_neon` while keeping their saved premium per-style configurations intact.

## 6. AI Command Tools
- `list_overlay_styles()` — returns all 11 style names, IDs, and locked/unlocked status.
- `set_overlay_style(style_id)` — switches active overlay style (enforces plan gating).
- `update_overlay_setting(key, value)` — updates color, height, glow, waveform, speed, timeout, sound, dim, blur, etc.
- `reset_overlay_style()` — resets active style (or resets to default `venom_neon`).
- `preview_overlay_style(style_id)` — launches live demo preview over the screen.

## 7. Files Created / Modified
- `docs/BOTTOM_SHEET_OVERLAY.md`
- `app/build.gradle.kts`
- `app/src/main/java/com/venomai/free/overlay/OverlayState.kt`
- `app/src/main/java/com/venomai/free/overlay/OverlayLifecycleOwner.kt`
- `app/src/main/java/com/venomai/free/overlay/data/OverlayStyleModels.kt`
- `app/src/main/java/com/venomai/free/overlay/data/OverlayStyleRegistry.kt`
- `app/src/main/java/com/venomai/free/overlay/data/OverlaySettingsRepository.kt`
- `app/src/main/java/com/venomai/free/overlay/ui/styles/*.kt` (11 style files + shared renderer)
- `app/src/main/java/com/venomai/free/data/wakeword/VenomOverlayController.kt`
- `app/src/main/java/com/venomai/free/data/wakeword/WakeWordForegroundService.kt`
- `app/src/main/java/com/venomai/free/settings/overlay/VoiceOverlaySettingsScreen.kt`
- `app/src/main/java/com/venomai/free/data/live/GeminiLiveClient.kt`
- `app/src/main/java/com/venomai/free/data/tools/VenomToolRegistry.kt`
- `app/src/main/java/com/venomai/free/ui/screens/SettingsScreen.kt`
- `app/src/main/java/com/venomai/free/MainActivity.kt`
- `app/src/main/java/com/venomai/free/data/model/VenomModels.kt`
