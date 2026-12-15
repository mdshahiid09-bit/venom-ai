# Venom AI `v1.0.222` — Long Multi-Step Chained Commands, YouTube Subscribe/Bell-All/Unsubscribe & Timed Voice Wake-Up Guide

## 1. YouTube Channel Subscribe + Bell All & Confirmed Unsubscribe (`play_youtube`)
- **Subscribe + Bell All (Direct Auto-Execute):**
  - Command: *"YouTube kholo, MrBeast channel subscribe karo aur bell icon par click karke All par set kar do."*
  - Tool call: `play_youtube(action="subscribe_channel", query="MrBeast")`
  - Accessibility flow (`VenomAccessibilityService.armYouTubeChannelSubscription`):
    1. Launches YouTube search for the target channel.
    2. Taps the **Subscribe** button (or opens the channel row if needed).
    3. Opens the **Notifications / Subscribed** bell pill and selects **All** (`All` / `सभी`).
- **Confirmed Unsubscribe (Confirmation Guarded):**
  - Command: *"MrBeast channel unsubscribe kar do."*
  - First call: `play_youtube(action="unsubscribe_channel", query="MrBeast")` -> returns `CONFIRMATION_REQUIRED`.
  - After user confirms (*"Haan kar do"*): `play_youtube(action="unsubscribe_channel", query="MrBeast", confirm=true)` -> opens channel -> taps **Subscribed** -> taps **Unsubscribe** -> confirms Android/YouTube dialog.
- **Random Hindi Song:**
  - Command: *"YouTube kholo ek hindi random song play karo."*
  - `play_youtube(action="play", query="random hindi song")` automatically selects a fresh randomized Hindi hit track and auto-plays the top real video.

## 2. Precision Timed Voice Wake-Up / Countdown Notify (`TimedActionSchedulerEngine`)
- Command: *"Venom mujhe 15 second ke baad jagana"* or *"10 second ke baad notify karna voice se."*
- Tool call: `task_agent_gateway(action="voice_wakeup", delay_seconds=15, prompt="Uth jao! 15 second complete ho gaye.")`
- Behavior:
  - Runs in background with a bounded partial `WakeLock` + `MultiActionForegroundService` live notification.
  - When countdown hits `0`:
    - **If Live session is connected:** speaks immediately via `GeminiLiveClient.sendGuaranteedSpokenDirective()`.
    - **If app is backgrounded or screen is OFF:** plays notification wake-up chime + posts high-priority notification + speaks aloud via offline Hindi/Hinglish TTS.

## 3. Long Multi-Step Chained Commands (`run_command_chain`)
- Example Command: *"YouTube kholo ek hindi random song play karo phir Instagram app kholo, aur 10 second ke baad flashlight on karna uske baad 15 second ke baad flashlight off kar dena."*
- Tool call: `task_agent_gateway(action="run_command_chain", prompt="YouTube + Instagram + Timed Torch", steps_json="[...]")`
- Behavior:
  - Preserves **EXACT chronological user order** (never reorders `set_torch` ahead of `play_youtube` or `open_app`).
  - Runs silently in background via `MultiActionForegroundService` with live step-by-step progress notification and a **Cancel** action button.
  - Auto-retries transient step failures once, continues independent steps, and delivers **1 crisp honest spoken summary** once the full chain completes.
- Cancel anytime: *"Saare pending commands cancel kar do"* -> `task_agent_gateway(action="cancel_command_chain")`.

## Architecture & Invariants Preserved
- Exact `67` total tools in `GeminiLiveClient.buildAllToolsJsonArray()` and `20` tools in `buildCompactLiveToolsJsonArray()` preserved (`GeminiLiveCompactTpmTest` untouched).
- Zero `androidx.compose.material.icons.*` usage.
