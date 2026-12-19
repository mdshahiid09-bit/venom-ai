# Venom AI — Tasks Tab Redesign V2 (UI/UX-Only)

## Scope & Strict Boundary
100% UI/UX redesign of **Chat > Tasks Tab**, **Tasks Header & Glass Switcher**, and **Full-Screen Image Experience**.

- **Modified files (3 Kotlin UI + 1 doc):**
  - `app/src/main/java/com/venomai/free/ui/screens/ChatScreen.kt`
  - `app/src/main/java/com/venomai/free/ui/screens/TasksTabContent.kt`
  - `app/src/main/java/com/venomai/free/ui/screens/TaskMediaModals.kt`
  - `docs/TASKS_TAB_REDESIGN_V2.md`
- **Intentionally untouched:** `agy` engine, `venom_agy_bridge.mjs`, PRoot/Linux Engine, Auth Vault, Watchdog, Keep-Alive, `TaskAgentOrchestrator.kt`, `TaskAgentModels.kt`, `build.gradle.kts`, `AndroidManifest.xml`, ProGuard, GitHub workflows, Transcript tab body, and Bottom Navigation Bar + center mic button.

Logic/agy setup unchanged confirmed.

## Design Tokens (`TasksUiTokens` V2)
- Near-black background (`#0A0D12`) with white-alpha glass layers (`4%`, `6%`, `9%`).
- `1dp` hairline borders (`white 10%–14%`).
- Subtle desaturated Venom blue accent (`#60A5FA` / `#3B82F6`) reserved only for active indicators, focus border glow, running state, enabled Send, active session bar, and code accents.
- No colorful header chips (green Console, yellow Folder, blue Settings removed from chat screen).

## Before / After Component Mapping
| Component | Before | After (V2) |
| --- | --- | --- |
| Header (Tasks tab) | Heavy header with `ADMIN • CREATOR` badge, Trash, Settings | Single 56dp glass row: Drawer button (with live dot badge), `"Tasks"` + mono status pill, `+ New`, `More` (three dots) |
| Switcher | 44dp solid blue gradient pill | 40dp slim glass track with white-alpha indicator + subtle blue bottom glow |
| Old AGY Card | Stacked top bar (`+ New`, `History`, session tabs, colored chips) | Removed from chat screen; all actions relocated to Header / Left Drawer / Overflow Menu |
| History | Modal AlertDialog popup | Left slide-in glass drawer (82% width, max 360dp, black 50% scrim, `BackHandler`, New Chat, Search, Pinned + Recent, long-press Pin/Rename/Delete, footer `ADMIN • CREATOR` + engine status) |
| Overflow Menu | None | Glass dropdown with Engine Info + `ADMIN • CREATOR`, Console, Folder, Files (count), Settings (Agy Studio), Chat settings, Clear chat |
| Empty State | Boxed card + 4 suggestion chips | Breathing Canvas Glass Orb + time-based greeting (`Good morning`/`afternoon`/`evening`/`night`) + `"Kya banana hai aaj?"` |
| Messages | Boxed bubbles for both User and Agy | User right-aligned `white 9%` glass bubble (`20dp`/`6dp`); Agy flat directly on background |
| Code Blocks | Plain monospace + static `Copy` | Darker glass surface, lightweight syntax highlighting, `Copy` flips to `Copied` for 1.5s |
| Image Card | `ContentScale.Crop` + fixed `170dp` height | `ContentScale.Fit` + real aspect ratio via `inJustDecodeBounds` (portrait capped `~56%` screen height) + corner Info `(i)` button + Preview/Download/Share/Info |
| Full-Screen Viewer | Dialog without `decorFitsSystemWindows = false` or Info sheet | Edge-to-edge (`usePlatformDefaultWidth = false, decorFitsSystemWindows = false`), `ContentScale.Fit`, pinch (`1x–5x`), double-tap (`1x <-> 2.5x`), pan clamping, swipe-down dismiss, safe-area top bar (`Save`, `Share`, `Info`, `Close`), non-clipped bottom `Edit prompt + Regenerate` bar (`navigationBarsPadding` + `imePadding`) |
| Info Sheet | None | Shows Prompt, File name, Format, Resolution (`inJustDecodeBounds`), Size, Created, Location, Engine, Model, Effort, Mode (hides missing fields, zero `"N/A"`) |
| Composer | Dark opaque rounded bar | Glass pill (`28dp`), hairline border with blue focus glow, single-line ellipsis placeholder, `1..5` lines |

## Root Causes Fixed (Images & Clipping)
1. **Chat image cropping:** `ArtifactInlineCard` used `ContentScale.Crop` with a fixed `170dp` height. Fixed using `BitmapFactory.Options().apply { inJustDecodeBounds = true }` + `ContentScale.Fit`.
2. **Bottom clipping:** `LazyColumn` lacked extra bottom `contentPadding` and scroll-to-latest recovery. Added `PaddingValues(top = 8.dp, bottom = 28.dp)` and a floating `"Latest ↓"` pill.
3. **Viewer Regenerate bar cut-off:** `TaskArtifactPreviewDialog` omitted `decorFitsSystemWindows = false` and separate `navigationBarsPadding()` + `imePadding()` on the bottom bar. Fixed with full edge-to-edge window flags and safe-area insets.
4. **Info sheet omitted fields:** `TaskMediaArtifact` does not store per-image elapsed duration or per-image step timeline; those are cleanly omitted (zero `"N/A"`) without changing any data model.

## Static Verification & Device Test Checklist
- Static string-aware Kotlin check passed: `brace=0`, `paren=0`, `bad_escapes=0`, zero `material-icons-extended` imports across all 3 Kotlin files.
- Verified `TaskAgentOrchestrator` method names: `createNewSession`, `switchSession`, `togglePinSession`, `deleteSession`, `stopActiveTask`.
- Gradle compile verification runs on GitHub Actions CI after pushing `feature/tasks-tab-redesign-v2`.
- [ ] Chat screen has no History button, `+ New`, session tabs, or colored chips
- [ ] Left drawer opens/closes smoothly, Search filters, Pin/Rename/Delete work
- [ ] Overflow menu actions (Console, Folder, Files, Settings, Chat settings, Clear) work
- [ ] Portrait and landscape images show full frame in chat and viewer with no cropping
- [ ] Viewer `Edit prompt + Regenerate` sits cleanly above nav bar & keyboard
- [ ] Info sheet shows available metadata only with no `"N/A"`
- [ ] Transcript tab and bottom navigation bar remain untouched
