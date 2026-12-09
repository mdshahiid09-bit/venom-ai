## v1.0.123 (Build 124) — Build Studio AI Coding IDE Upgrade
- **Permanent 8-Tier Android Back Navigation Fix**: Centralized back stack (`StudioBackStackState`) with native `BackHandler` and Android 15+ predictive back support — closes dialogs, sheets, drawer, nested settings, project detail, editor tabs, and secondary screens in order, with controlled exit confirmation at root.
- **10 Dedicated Claude-Inspired IDE Screens**: Home Workspace, AI Chat, Projects, Real Tree File Explorer, Multi-Tab Syntax-Highlighted Code Editor (with 1.5s Autosave, Search & Checkpoint Restore), Multi-Session Persistent Shell Terminal, Real Localhost Live Preview (Mobile/Tablet/Desktop + JS Runtime Error Capture + 1-tap AI Fix), Agent Activity, Chat History, and Settings Hub (10 nested sub-screens).
- **Real AI-Terminal Integration & React 18 Starter**: AI coding commands execute in the shared workspace and stream directly into the active persistent terminal session; React 18 + Vite starter templates render live on `127.0.0.1`.

# Venom Ai — Release v1.0.122 (Build 123)

## What's New — Gemini / Claude-Style Build Studio Coding Workspace
- **Full App UI Design Theme Sync (`Theme.kt`)**:
  - `VenomBuildStudioTheme` now automatically adopts whatever UI Design Theme is active in Venom AI (Obsidian Gold, Cyberpunk, Neon Glass, Emerald Matrix, Midnight Violet, Claymorphism, Dark/Light) — no more hardcoded mismatched dark navy colors.
- **4-Tab Gemini / Claude Coding Workspace (`Chat` | `Code` | `Preview` | `Terminal`)**:
  - **Clean Top Bar**: Eliminated truncated titles and scattered buttons.
  - **Chat Tab**: Rich Markdown rendering (headings, bullets, bold, dark monospace syntax-styled code blocks with 1-tap Copy), inline **▶ Run Live Preview** & **</> Open in Code** cards right inside AI replies whenever a website or file is built, and a sleek bottom pill composer.
  - **Code Tab**: Interactive multi-file coding workspace with **+ New File**, **Rename**, **Delete**, **Save**, **▶ Run**, and **Export ZIP**.
  - **Preview Tab**: Real embedded Android `WebView` with JS & automatic local CSS/JS inlining so websites run live in 1 tap right inside Build Studio (plus Reload & Open in Chrome).
  - **Terminal Tab**: Built-in interactive workspace shell supporting `ls`, `tree`, `pwd`, `cat`, `mv` (rename), `touch`, `mkdir`, `rm`, `help`, `clear`, and Android `sh` commands — automatically syncing file edits & renames with the Code tab!
- **All v1.0.121 Fixes Included**: 4-Layer Camera Privacy Lock, Gemini-Style Wake Overlay, Default Digital Assistant, Voice Close Commands, and Ultra-Light ~20–25 MB `arm64-v8a` APK with 1-tap Vosk auto-download.
