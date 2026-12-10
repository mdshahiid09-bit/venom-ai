# Venom AI — Full Phone Screen Vision & 4-Side Edge Neon Overlay

## 1. Overview
This specification defines Venom AI's crystal-clear, low-latency full-screen vision pipeline and the 4-side thin running neon edge animation overlay that visually signals when Venom AI is actively viewing the user's phone screen.

## 2. Full Phone Screen Vision Fix (Low Latency)
### Root Cause of Previous Limitation
`res/xml/venom_accessibility_config.xml` previously restricted `android:packageNames` to `com.whatsapp,com.whatsapp.w4b,com.google.android.youtube` and lacked `android:canTakeScreenshot="true"`. As a result, Venom AI could not read other apps, the home screen, or capture direct screen pixels.

### Upgraded Architecture
1. **Unrestricted Accessibility Scope**:
   - Remove `android:packageNames` so `VenomAccessibilityService` can inspect any active app or home screen.
   - Enable `android:canTakeScreenshot="true"` and `flagIncludeNotImportantViews`.
2. **In-Memory Low-Latency Screen Capture (`VenomAccessibilityService.captureScreenJpegFast`)**:
   - Uses `AccessibilityService.takeScreenshot(Display.DEFAULT_DISPLAY, ...)` on Android 11+ (API 30+).
   - Converts the `HardwareBuffer` to a software `Bitmap`, scales smoothly to `maxDim = 1080px`, and compresses to JPEG (`quality = 82`) directly in memory (zero disk writes).
   - Pushes the JPEG bytes immediately into `GeminiLiveClient.sendVideoFrame(jpegBytes, bypassCameraGate = true)` while `ScreenVisionManager.captureScreenSummary()` extracts up to 65 UI elements (`clickable`, `editable`, coordinates).

## 3. 4-Side Thin Running Neon Edge Animation Overlay
### Window Architecture
- Managed by `EdgeVisionOverlayController` using `WindowManager` (`TYPE_APPLICATION_OVERLAY`).
- Flags: `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS` so touches pass through seamlessly to the underlying app.
- Adapts to `WindowInsets` (`RoundedCorner` / `DisplayCutout` on Android 12+) so the thin neon border hugs all 4 edges and rounded corners on every Android device.

### 1 Free Default + 10 Paid Neon Animations (`EdgeAnimationStyle`)
- **Free (All Plans)**:
  1. `venom_neon_edge` — **Venom Neon Edge** (Cyan `#00E5FF` → Electric Blue → Neon Green `#39FF14`)
- **Paid (PRO / MAX Plans)**:
  2. `cyber_crimson` — **Cyber Crimson** (Neon Red / Magenta sweep)
  3. `electric_violet` — **Electric Violet** (Deep Violet / Ultraviolet comet)
  4. `solar_gold` — **Solar Gold** (Amber / Gold plasma)
  5. `matrix_emerald` — **Matrix Emerald** (Digital green pulse)
  6. `plasma_magenta` — **Plasma Magenta** (Hot Pink / Magenta dual-orbit)
  7. `arctic_ice` — **Arctic Ice** (Ice Cyan / Frost White shimmer)
  8. `inferno_pulse` — **Inferno Pulse** (Flame Orange / Red)
  9. `galaxy_nebula` — **Galaxy Nebula** (Cosmic Purple / Starlight Blue)
  10. `hologram_prism` — **Hologram Prism** (Full-spectrum iridescent loop)
  11. `liquid_chrome` — **Liquid Chrome** (Silver / Platinum metallic sweep)

## 4. Dedicated Settings Section & Plan Gating
- **Settings → Screen Vision & Edge Glow** (`AppScreen.ScreenEdgeSection`)
- Persisted via DataStore (`EdgeVisionRepository`) as `Flow<EdgeVisionSettings>`.
- Controls: Enable/Disable, Style Gallery (1 Free + 10 PRO/MAX locked), Live Preview button, Thickness (`2dp–8dp`), Animation Speed (`0.5x–2.5x`), Reset to Default.
- Plan gating uses `PlanEntitlementEngine` as the single source of truth; expired/Free users automatically fall back to `venom_neon_edge` while preserving saved premium settings.

## 5. AI Command Tools
- `list_edge_styles()` — lists available & locked edge neon styles.
- `set_edge_style(style_id)` — switches active 4-side edge animation (respects plan gating).
- `update_edge_setting(key, value)` — updates `enabled`, `speed`, `thickness`, `color`.
- `preview_edge_style(style_id)` — triggers a live 4-second edge preview on screen.

## 6. Files Created / Modified
- `docs/SCREEN_VISION_EDGE.md`
- `app/src/main/res/xml/venom_accessibility_config.xml`
- `app/src/main/java/com/venomai/free/data/tools/VenomAccessibilityService.kt`
- `app/src/main/java/com/venomai/free/data/tools/ScreenVisionManager.kt`
- `app/src/main/java/com/venomai/free/data/tools/VenomToolRegistry.kt`
- `app/src/main/java/com/venomai/free/overlay/edge/EdgeVisionStyleModels.kt`
- `app/src/main/java/com/venomai/free/overlay/edge/EdgeVisionRepository.kt`
- `app/src/main/java/com/venomai/free/overlay/edge/EdgeVisionOverlayController.kt`
- `app/src/main/java/com/venomai/free/settings/overlay/ScreenEdgeSettingsScreen.kt`
