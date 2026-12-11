# Venom AI — Screen Vision Glow Studio & Voice Pronunciation Fix (`v1.0.157`)

**Version:** `v1.0.157` (`versionCode = 158`)  
**Date:** 2026-12-11  
**Availability:** **100% FREE across all plans (`FREE`, `PRO`, `MAX`)**

---

## 1. Overview

Whenever Venom AI views your screen (e.g. *"screen dekho"*, `read_screen_tool`, `screen_action_tool`, or live screen vision), a touch-pass-through 4-side animated neon border glows smoothly around all 4 physical edges of the device so you always have clear, futuristic visual feedback.

`v1.0.157` introduces the dedicated **Screen Vision Glow Studio** section — accessible directly from **Menu Hub** and **Settings** — with **20 FREE animations**, **10 motion modes**, deep customization, optional **Hey Venom / Voice Listening** trigger, and full AI voice/chat control.

---

## 2. Architecture & Files

| File | Responsibility |
|---|---|
| `overlay/edge/EdgeVisionStyleModels.kt` | Defines `EdgeMotionMode` (10 modes), `EdgeGlowDirection` (`CLOCKWISE`, `REVERSE`, `DUAL_OPPOSITE`), `EdgeAnimationStyle`, `EdgeVisionSettings`, and `EdgeStyleRegistry` (20 FREE styles). |
| `overlay/edge/EdgeVisionRepository.kt` | Persists all glow settings in Jetpack DataStore (`venom_edge_vision_prefs`), including multi-color custom gradient hex values, manual/auto corner radius, direction, and optional voice-listening trigger. Keeps all 20 styles unlocked on every plan. |
| `overlay/edge/EdgeVisionOverlayController.kt` | Renders the hardware-fitted, touch-pass-through 4-side Compose Canvas overlay (`EdgeNeonOverlayCanvas`) across all 10 motion modes, 3 directions, auto/manual corner radius, and custom 3-color gradients. Exposes `show(...)`, `showIfVoiceTriggerEnabled(...)`, and `hide()`. |
| `settings/overlay/ScreenVisionGlowStudioScreen.kt` | Dedicated Studio UI with Master Toggle, `100% FREE • ALL PLANS` badge, overlay permission prompt, Live Full-Screen Preview button, Triggers card, 20-style animated preview grid, Direction selector, Corner Radius / Thickness / Speed / Glow Intensity sliders, 3-color Custom Gradient Picker, and Reset All. |
| `overlay/data/OverlayAiToolHandler.kt` | Handles `list_edge_styles`, `set_edge_style`, `update_edge_setting` (`enabled`, `thickness`, `speed`, `color`, `direction`, `corner_radius`, `voice_trigger`), and `preview_edge_style` — all unlocked FREE on every plan. |
| `data/model/PlanEntitlementEngine.kt` & `security/EntitlementManager.kt` | Marks all edge glow tools (`list_edge_styles`, `set_edge_style`, `update_edge_setting`, `preview_edge_style`) and `PaidFeature.PREMIUM_EDGE_STYLES` as 100% FREE while keeping all other paid plan security gates intact. |
| `data/model/VenomModels.kt`, `MainActivity.kt`, `SettingsScreen.kt`, `MenuHubScreen.kt` | Adds `AppScreen.ScreenVisionGlowStudioSection` and entry cards (`20 FREE` badge) in Menu Hub and Settings. |

---

## 3. All 20 FREE Styles & 10 Motion Modes

| # | Style Name | Motion Mode |
|---|---|---|
| 1 | Venom Neon Edge | Dual Comet |
| 2 | Gemini Aurora Flow | Aurora Flow |
| 3 | Cyber Crimson | Pulse Chase |
| 4 | Electric Violet | Orbit Wave |
| 5 | Solar Gold | Dual Comet |
| 6 | Matrix Emerald | Pulse Chase |
| 7 | Plasma Magenta | Orbit Wave |
| 8 | Arctic Ice | Breathing |
| 9 | Inferno Pulse | Dual Comet |
| 10 | Galaxy Nebula | Orbit Wave |
| 11 | Hologram Prism | Prism Sweep |
| 12 | Liquid Chrome | Breathing |
| 13 | Lightning Arc | Lightning |
| 14 | Corner Radar | Corner Radar |
| 15 | Liquid Rainbow | Liquid Rainbow |
| 16 | Cyber Heartbeat | Cyber Pulse |
| 17 | Sunset Aurora | Aurora Flow |
| 18 | Midnight Sapphire | Corner Radar |
| 19 | Toxic Acid Volt | Lightning |
| 20 | Hypernova Spectrum | Liquid Rainbow |

---

## 4. Customization & Triggers

- **Animation Direction:** `Clockwise`, `Reverse`, or `Dual Opposite` (counter-rotating halo & core).
- **Border Thickness:** `2.0 dp` – `10.0 dp`.
- **Animation Speed:** `0.4x` – `2.5x`.
- **Glow Intensity:** `10%` – `100%`.
- **Corner Radius:** `Auto (Device)` (reads hardware `RoundedCorner` insets on Android 12+) or manual `0 dp` – `64 dp`.
- **Custom Multi-Color Gradient:** Pick independent Color 1 (Primary), Color 2 (Secondary), and Color 3 (Accent) swatches, or clear back to style defaults.
- **Triggers:**
  - Always activates automatically when Venom AI watches your screen (`read_screen_tool`, `screen_action_tool`).
  - Optional toggle **Also Glow on Hey Venom / Voice Listening** (`triggerOnVoiceListening`) triggers edge glow when the wake word activates.

---

## 5. Bug Fix — "Venom A.I." Voice Pronunciation

- **Root Cause:** In Hindi/Hinglish voice announcements (especially software update notices in `VenomViewModel.kt:3867-3868`), Gemini Live sometimes pronounced `"AI"` as a single Hindi syllable (`"ऐ"` / `"eye"`) instead of two separate English letters.
- **Permanent Fix:**
  - Added a mandatory **Pronunciation Rule** to `SystemPromptEngine.kt` (`buildIdentitySection`) instructing the assistant to always pronounce `"AI"` clearly as two separate English letters **"A. I." ("वेनम ए-आई" / "Venom A-I")**.
  - Updated the live update announcement prompt in `VenomViewModel.kt` to explicitly guide **"Venom A.I." ("वेनम ए-आई")** pronunciation.

---

## 6. Manual Verification Steps

1. Open **Menu Hub** or **Settings** → tap **Screen Vision Glow Studio (`20 FREE`)**.
2. Verify all 20 styles show `FREE` (zero lock icons, zero paywall) on a FREE plan account.
3. Tap any style (e.g. **Gemini Aurora Flow**, **Lightning Arc**, **Corner Radar**) and verify the live 4-side screen glow previews around all 4 edges.
4. Adjust **Direction** (`Dual Opposite`), **Corner Radius**, **Thickness**, **Speed**, **Glow Intensity**, and **Color 1 / 2 / 3**, then tap **Live Full-Screen Preview**.
5. Ask Venom AI *"Screen dekho"* — verify your customized glow runs around all 4 screen edges.
6. Enable **Also Glow on Hey Venom / Voice Listening** and say *"Hey Venom"* — verify the glow triggers on wake word too.
7. Trigger/check an update announcement or ask *"Tumhara naam kya hai?"* — verify Venom clearly pronounces **"Venom A.I." ("वेनम ए-आई")**.
