# `image_generate` Tool & Dedicated Image Generate Settings (`v1.0.143`)

## Overview
The `image_generate` tool lets Venom AI generate, monitor, and analyze images 100% by voice or text command using the user's chosen destination:
- **ChatGPT App** (`com.openai.chatgpt`) — Accessibility auto-open, auto-type, auto-send, wait & capture, and Vision analysis.
- **Gemini App** (`com.google.android.apps.bard` with fallback to `com.google.android.googlequicksearchbox`) — Accessibility auto-open, auto-type, auto-send, wait & capture, and Vision analysis.
- **Custom App** — User-chosen Android package name + display label (selected from installed apps or typed manually).
- **Tasks Tab (In-App API)** — Generates directly inside Chat → Tasks tab using the configured Image Generation API (Google Gemini/Imagen, OpenRouter/Flux, OpenAI, or Custom) with inline Preview, Download, Share, and Regenerate cards.

## Conversational Brainstorm & Execution Flow
1. **Idea Discovery**: If the user says *"Ek image banao"* without specifying a subject, Venom AI asks *"Kaunsi image banani hai?"*. Once the user shares an idea (e.g., *"ek futuristic car"*), Venom AI suggests 2–3 creative style enhancements (lighting, camera angle, cinematic/3D/anime style) before generating.
2. **Smart Target Execution**:
   - **External App Mode (ChatGPT / Gemini / Custom App)**:
     - If `VenomAccessibilityService` is active and the selected app is installed: launches the app, injects the prompt into the input field, taps Send, reports live status (*"ChatGPT mein image ban rahi hai..."*), waits for generation, captures the screen JPEG via `VenomAccessibilityService.captureScreenJpegFast()`, forwards the frame to Gemini Live vision (when connected), and runs automatic post-generation analysis.
     - If Accessibility Service is OFF or the target app is not installed and **Smart Fallback to Tasks Tab API** is enabled: automatically generates the image in **Chat → Tasks** tab via API so the command never dead-ends.
   - **Tasks Tab Mode**:
     - Dispatches directly to `TaskAgentOrchestrator` in `GENERATE_IMAGE` mode, saves the generated PNG as a previewable/downloadable card in the Tasks tab, and runs automatic analysis.
3. **Post-Generation Analysis**:
   - Automatically analyzes the generated image (or external app screenshot) and describes the visual details, composition, and optional improvements back to the user in voice/chat.
4. **Voice Target Switching**:
   - Users can switch providers anytime by voice: *"Image provider ChatGPT set karo"*, *"Gemini app par switch karo"*, *"Tasks tab mein image generate karo"*, etc.

## Tool Schema (`image_generate`)
- `action` (required): `generate` | `analyze_last` | `set_target` | `get_status`
- `prompt` (optional): Full detailed image prompt for `generate`.
- `target` (optional): `chatgpt` | `gemini` | `custom_app` | `tasks_tab`.
- `custom_package` / `custom_app_name` (optional): Used when switching to a custom app.

## Dedicated Settings Screen
- Located in **Main Settings Hub** (`AppScreen.ImageGenerateSection` → `ImageGenerateSettingsScreen.kt`).
- Controls: Active Target selector (ChatGPT / Gemini / Custom App / Tasks Tab), Installed App quick picker for Custom App, Creative Suggestions toggle, Live Progress Status toggle, Auto-Analyze toggle, Smart Fallback to Tasks Tab toggle, and External App Wait Duration (15s–45s).
