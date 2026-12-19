# Venom AI — Tasks Tab: Image Studio

## Scope & Safety
- **Added (3 modular Kotlin files):**
  - `app/src/main/java/com/venomai/free/ui/screens/imagestudio/ImageStudioSupport.kt`
  - `app/src/main/java/com/venomai/free/ui/screens/imagestudio/ImageGeneratingDotGrid.kt`
  - `app/src/main/java/com/venomai/free/ui/screens/imagestudio/ImageStudioToolOverlays.kt`
- **Updated (2 UI files + 1 doc):**
  - `app/src/main/java/com/venomai/free/ui/screens/TaskMediaModals.kt`
  - `app/src/main/java/com/venomai/free/ui/screens/TasksTabContent.kt`
  - `docs/IMAGE_STUDIO.md`
- **Untouched:** agy CLI, PRoot/Linux Engine, Bridge, Auth Vault, Watchdog, Keep-Alive, `TaskAgentOrchestrator.kt`, `TaskAgentModels.kt`, `VenomViewModel.kt`, Gradle, Manifest, ProGuard, GitHub workflows.

agy setup unchanged confirmed.

## Features Built
1. **Generating Animation (`ImageGeneratingDotGrid.kt`):**
   - Canvas dot-grid wave (`<600` dots, single `rememberInfiniteTransition` phase, zero per-dot state, reduce-motion respected).
   - Real step text (`Crossfade(200ms)`) or static `"Generating image..."`.
   - Bottom-right elapsed timer pill (zero fake percentages!).
2. **Result Polish (`TasksTabContent.kt`):**
   - `"HD Image Created"` green label ONLY when `max(w, h) >= 1024px` (read-only `inJustDecodeBounds`), else `"Image Created"`.
   - Auto-title parsed safely via `parseImageStudioReply(...)` with fallback to cleaned filename.
   - Quick Share glass circle (bottom-right), Info `(i)` (top-right), Favorite star badge (top-left), More menu (Favorites toggle, Image info).
   - Save toast with `40dp` thumbnail + `"Image saved. Share it with someone."` + Share button (`3.5s` auto-dismiss).
3. **Viewer Tools (`TaskMediaModals.kt` + `ImageStudioToolOverlays.kt`):**
   - 5-tool bottom bar: **Edit**, **Markup**, **Resize**, **Remove**, **Regen** (preserves existing Regenerate bar!).
   - **Markup (local):** Pen, Rect, Circle, Arrow, Eraser, colors, Undo/Redo, Save new `_markup.png`, `"Use for Edit"` handoff.
   - **Resize (local):** Presets (Original, 1:1, 4:5, 9:16, 16:9), custom W×H with lock, JPG/PNG + quality, live expected byte estimate, saves new `_resized.*` copy (pixel scale/crop only, not AI upscale).
   - **Edit (AI):** Tap to drop numbered pins + per-pin notes + general edit prompt, attaches image (+ optional markup copy) via existing `onSubmitTask(...)` pipeline.
   - **Remove (AI):** Brush mask export (`_remove_mask.png`) + dispatch via existing `onSubmitTask(...)` pipeline.
4. **Image Style System (`ImageStyleDirectives`):**
   - Opt-in **Image Mode** inside composer `+` sheet with 8 chips (`Auto`, `Cinematic HD`, `Portrait`, `Anime`, `3D Render`, `Illustration`, `Logo/Poster`, `As-is`).
   - Enhance prompt toggle (forced OFF on `As-is`).
   - Removable `"Image: <Style> ×"` chip + optional `"Image mode on karo?"` suggestion chip.
   - Directives live in `ImageStyleDirectives` constant object (`ImageStudioSupport.kt`).

## Limitations & Fallbacks
- No real percent value is exposed by agy NDJSON stream → dot-grid shows indeterminate wave + live elapsed timer pill.
- Mic button inside AI Edit overlay is omitted because no standalone reusable Compose speech-to-text utility exists for `TasksTabContent`.
- Edit/Remove quality depends on the active agy image model.
- Original image files are never overwritten; all local outputs write new files with suffixes.
