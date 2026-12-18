# Tasks Tab Premium UI Upgrade (UI-Only)

## Scope
**Modified (UI Presentation Only):**
- `app/src/main/java/com/venomai/free/ui/screens/ChatScreen.kt`
- `app/src/main/java/com/venomai/free/ui/screens/TasksTabContent.kt`
- `docs/TASKS_TAB_UI_UPGRADE.md`

**Untouched (Verified Read-Only):**
- Antigravity CLI (`agy`) integration, Built-In Linux Engine (PRoot/RootFS/Node 22), Bridge (`venom_agy_bridge.mjs`), Auth Vault, Keep-Alive, Watchdog, Models Sync, Quota, Hidden Terminal, Storage Paths, Gradle, `AndroidManifest.xml`, ProGuard, GitHub workflows, Transcript tab body, and Bottom Navigation Bar.

## Design Tokens (`TasksUiTokens`)
- Radii: Chip `12dp`, Card `18dp`, Bubble `20dp`, Composer `28dp`.
- Borders: `1dp` subtle (`#1EFFFFFF` / accent glow on active/user bubbles).
- Palette: Existing Dark Obsidian & Neon Blue (`#0C1322`, `#111A2E`, `#2563EB -> #38BDF8`, `#10B981`, `#FB7185`).
- Icons: Vector only (`painterResource` + Compose `Canvas`), zero emojis.

## Component-Wise Upgrades
1. **Header (`ChatScreen.kt`)**: Refined `ADMIN • CREATOR` pill (no star emoji, letter-spaced `10sp`), toned-down red tint on Delete button.
2. **Transcript / Tasks Switcher (`ChatScreen.kt`)**: Fixed white-on-white contrast bug using a `44dp` dark-glass track with animated sliding blue-gradient pill indicator (`240ms FastOutSlowInEasing`) and guaranteed crisp white active text.
3. **AGY Engine Card (`TasksTabContent.kt`)**: Added live pulsing status dot (faster pulse while running), kept 2-row studio layout + Termux multi-session tabs intact.
4. **Empty State (`TasksTabContent.kt`)**: Added custom vector terminal icon, Hinglish title ("Kya banana hai?"), and 4 prefill-only suggestion chips.
5. **User & Agy Bubbles (`TasksTabContent.kt`)**: Right-aligned content-wrapping user bubble with blue gradient & bottom timestamp/copy; left-aligned Agy bubble with circular vector avatar, dark-glass surface, and improved Hindi/Hinglish line-height.
6. **Step / Running Timeline Card (`TasksTabContent.kt`)**: Completed check-circle vector badge, animated `LinearProgressIndicator` while running, tabular timer, tonal Stop button, smooth `AnimatedVisibility` Details.
7. **Markdown Code Blocks (`TasksTabContent.kt`)**: Darker `#060A12` container, horizontal scroll, top bar with `CODE` label and working `Copy` button.
8. **Composer (`TasksTabContent.kt`)**: Single-line ellipsis placeholder (fixes 2-line wrap / cursor overlap), `1..5` line growth, animated gradient Send button.

## Verification Checklist
- [ ] Switcher contrast readable on both `Transcript` and `Tasks`
- [ ] Smooth sliding tab indicator animation
- [ ] Composer placeholder single-line, no cursor overlap
- [ ] Empty state chips prefill only (no auto-send)
- [ ] Running card shimmer/progress bar, Stop, and Details expand smoothly
- [ ] Code blocks scroll horizontally and Copy works
- [ ] Agy engine, multi-session tabs, auth, and bottom nav unchanged

**Logic/agy setup unchanged confirmed.**
