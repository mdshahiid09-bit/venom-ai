# Venom Ai — Release v1.0.117 (Build 118)

## What's New & Fixed
- **60fps Live Orb Animations Fixed (`VenomOrb` + `PremiumOrbRenderers`)**:
  - Replaced conditional `rememberInfiniteTransition` with an unconditional monotonic `withFrameNanos` animation clock so applied Orbs animate smoothly at 60fps on HomeScreen (and never freeze to `phase = 0f` in Ultra Battery Saver or after screen switches).
  - Fixed AGSL `RuntimeShader` UV radius normalization (`iCenter` + `iRadius`) and cached the shader instance across frames (zero 60fps allocation churn), plus added animated Canvas fallback swirls and live voice-reactive aura ripple rings for all 30 Orbs (8 Free + 22 PRO).
- **1-Tap Sticky Bottom Apply Bar in Customization**:
  - Selecting any Free or PRO Orb anywhere in the 30-Orb gallery now slides up a floating bottom **Apply** bar with live mini-preview so you can activate it on HomeScreen in 1 tap without scrolling back to the top.
- **Auto-Synced Live Tool Inventory (48+ Active Tools)**:
  - Replaced all hardcoded `"21 tools"` references across `SystemPromptEngine`, `CustomerLicenseModels`, `AdminSystemAdvisor`, `BuyPlanScreen`, and `PlansLicenseScreen` with `GeminiLiveClient.getTotalDeclaredToolCount()` and `buildDynamicToolInventorySummary()`.
  - Venom AI now dynamically knows its exact live tool count (48 declared function tools + native Google Search grounding + Phase 4–8 multi-action gateways) and automatically updates whenever new tools are added in future releases.
- **Chat `+` Multimodal Attachment Picker (Images & Files)**:
  - Added a `+` button in the Chat input bar supporting **Photo / Image** (Gallery) and **Upload File** (PDF up to 4 MB via Gemini `inlineData`, plus TXT, MD, JSON, CSV, HTML, XML, Kotlin/Java/Python/JS/TS code files).
  - Includes removable pending attachment chips and full Gemini Multimodal Vision + Document Reading support (both in standalone Chat and live voice image streaming).
- **Full-Screen Real Camera UI for Live AI Vision**:
  - Upgraded Live Camera from a small corner PiP to an edge-to-edge **Full-Screen Real Camera** (`FullScreenLiveCameraOverlay`) with authentic camera controls: Flash/Torch toggle, 1x/2x optical/digital Zoom pills, Front/Back Lens Flip, rotation-corrected real-time JPEG streaming to Gemini Live Vision, a **Capture & Ask** shutter ring button, live AI caption overlay, and Live Mic toggle.

- **Universal UI Design Theme Contrast Fix (`Theme.kt` + `SectionScreens.kt` + `ChatScreen.kt`)**:
  - Replaced all hardcoded light chip/card backgrounds (`0xFFEEF3FD`) with theme-aware `VenomColors.GlassFillStrong` so Smart Memories category chips and selection rows are 100% readable across every dark and light UI theme (Obsidian Gold, Cyberpunk, Neon Glass, Emerald Matrix, Midnight Violet, Claymorphism).
  - Added WCAG luminance-aware `VenomColors.onAccent(...)` so filled accent buttons and active chips automatically pick crisp dark or white text on any accent color.
