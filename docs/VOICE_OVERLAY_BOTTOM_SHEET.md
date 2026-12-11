# Venom AI — Voice Overlay Bottom Sheet Architecture & Layout Guardrails

## Overview
The floating **Voice Overlay Bottom Sheet** (`VenomOverlayController` + `OverlaySharedComponents` + 11 themed style renderers) lets users interact with Venom A.I. over any app via voice or quick keyboard input.

## Root Cause Fixed (`v1.0.161`)
Previously, when `OverlayState.Speaking` displayed a multi-line reply card (up to `135.dp`) inside a sheet constrained by `OverlaySheetHeight.SMALL` (`max 320.dp`) or `MEDIUM` (`max 410.dp`), the parent `Column` ran out of vertical height before laying out `OverlayBottomActionBar`. Compose coerced the `40.dp` and `54.dp` circular buttons down to `~20.dp` height, turning circular buttons into squashed, broken horizontal pills.

## Permanent Layout & UI Guardrails
1. **Non-Squashable Bottom Action Bar (`OverlaySharedComponents.kt`)**:
   - `OverlayBottomActionBar` uses `Modifier.fillMaxWidth().requiredHeight(56.dp)` inside a subtle glass dock row (`Arrangement.SpaceEvenly`, `Alignment.CenterVertically`).
   - Side action buttons (`SmallActionCircle`: Keyboard/Chat, Cancel, Settings, Voice Mode) use **`Modifier.requiredSize(44.dp)`** with crisp **`20.dp`** centered vector icons (`ic_chat`, `ic_close`, `ic_settings`, `ic_mic`), ensuring `1:1` circular geometry and comfortable touch targets across all DPIs.
   - Center Stop / End Session button uses **`Modifier.requiredSize(52.dp)`** with a `2.2.dp` gradient ring and a clean `15.dp` rounded stop square (`RoundedCornerShape(4.dp)`).
2. **Safe Scrollable Speaking Card**:
   - `OverlayStateBodySection` constrains the `Speaking` reply container to `heightIn(min = 52.dp, max = 112.dp)` with `verticalScroll(rememberScrollState())`, so long answers scroll smoothly without pushing or clipping the bottom action bar.
3. **Generous Sheet Height Budgets (`OverlayStyleModels.kt`)**:
   - `SMALL`: `min = 310.dp`, `max = 400.dp`
   - `MEDIUM` (Default): `min = 350.dp`, `max = 470.dp`
   - `LARGE`: `min = 420.dp`, `max = 560.dp`
   - Applies automatically across all 11 overlay styles (`VenomNeon`, `AuroraWave`, `CyberPulse`, `GalaxyNebula`, `GlassFrost`, `HoloOrb`, `LiquidMetal`, `MatrixCode`, `MinimalMono`, `PlasmaFire`, `RetroTerminal`).
4. **Header Subtitle Deduplication**:
   - `OverlayHeaderRow` suppresses redundant `"Venom AI"` subtitles directly under the `"Venom AI"` title and displays clean live status labels (`Listening...`, `Thinking...`, `Speaking`, `Ready`, `Error`).

## Affected Files
- `app/src/main/java/com/venomai/free/overlay/ui/styles/OverlaySharedComponents.kt`
- `app/src/main/java/com/venomai/free/overlay/data/OverlayStyleModels.kt`
- `docs/VOICE_OVERLAY_BOTTOM_SHEET.md`
