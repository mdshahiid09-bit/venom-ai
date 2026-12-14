## v1.0.209 (Build 210) — Android 14+ Startup Crash Fix, Keystore Recovery & ProGuard Hardening
- **Startup Crash Fix (`FavoriteContactsRepository`, `EncryptedPrefsHelper`, `VenomViewModel`)**: Routed `FavoriteContactsRepository.create()` through fail-safe `EncryptedPrefsHelper.create()` (fixing synchronous `MasterKey` / `AEADBadTagException` launch crashes on update/re-install), added Keystore MasterKey alias recovery on permanent AEAD failure before in-memory fallback, and guarded all `VenomViewModel.init {}` stores, RTDB collectors, Google auth, and startup helpers in `runCatching`.
- **Android 14+ Foreground Service Hardening (`LiveSessionService`, `VenomBridgeService`, `TaskAgentOrchestrator`, `WakeWordForegroundService`)**: Guarded `startForeground(...)` with explicit `ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC` / `RECORD_AUDIO` permission verification and safe failure handling so `SecurityException` / `ForegroundServiceStartNotAllowedException` can never terminate app startup.
- **Release R8 / ProGuard Serialization Keeps (`app/proguard-rules.pro`)**: Added universal `com.venomai.free.**` Kotlinx Serialization rules plus explicit keeps for `security.**`, `data.contacts.**`, `auth.**`, `data.backup.**`, and `overlay.edge.**`.
- **Built-In Crash Logger (`VenomCrashGuard`)**: Installed chained `Thread.UncaughtExceptionHandler` in `VenomApplication.onCreate()` and `MainActivity.onCreate()` persisting redacted stacktraces to `filesDir/last_crash.txt`.

## v1.0.208 (Build 209) — Master Audit, P0 Security Hardening & Subsystem Repairs
- **Security & Release Integrity**: Removed `debug` keystore fallback from `release` build type; unified all secret stores under fail-closed `EncryptedPrefsHelper` with plaintext legacy migration & deletion; expanded diagnostic secret redaction; removed `geminiKeyPreview` leakage from Firebase RTDB sync; added SHA-256 signing certificate verification against installed package in `GitHubUpdateManager`; escaped dynamic HTML in `admin-panel-whatsapp/index.html`.
- **Voice, Audio & Voice Guardian**: Fixed fail-open `isOwner = true` fallback and `1200ms` duration rejection on 480ms/200ms real-time `VoiceGuardianEngine` checks; bounded `VoiceGateStateMachine` unvoiced frames; removed unused CMVN loop in `SpeakerEmbeddingEngine`; added `< API 31` Bluetooth SCO and `AudioDeviceCallback` hot-swap in `LiveAudioEngine`.
- **AI Engine, Tools, Build Studio & Updates**: Fixed `GeminiLiveClient.getLiveDeclaredToolNames()` (`63` -> `67` tools); implemented `run_website` preview tool; hardened Android 14/15 BAL `launchIntentSafelyOnMain`; made WhatsApp Accessibility auto-send report honest completion via `CompletableDeferred`; switched daily Voice/GF quota keys to IST server time; converted Firebase RTDB device binding to atomic `runTransaction`; enforced mandatory vs optional update handling in `ForcedUpdateScreen`; synchronized `venom_agy_bridge.mjs` copies and aligned `BuyPlanScreen` / `SectionScreens` / `VenomProjectsManager` / `MyProjectsGridScreen`.

## v1.0.207 (Build 208) — Gemini-Style Live Thinking Timeline, Tasks BackHandler & 2.0 GB Big Workspace
- **Gemini-Style Live Thinking Timeline (`TasksTabContent.kt` + `venom_agy_bridge.mjs`)**: Collapsible `"Thinking it through ^"` live step timeline with custom Canvas vector icons (`search`, `file`, `edit`, `cmd`, `think`, `ok`, `error`), crisp human-readable action summaries, and 50-step retention.
- **Tasks Tab `BackHandler` (`ChatScreen.kt` + `TasksTabContent.kt`)**: System Back button cleanly closes artifact preview, Big Workspace Explorer, or menus, prompts if a task is actively running (keep in background or stay), or returns to Live Transcript tab.
- **2.0 GB Big Workspace (`VenomLinuxSandbox.kt` + `BigWorkspaceExplorerDialog`)**: Expanded workspace cap from 200 MB to 2.0 GB (`VenomProjects` on external storage when permitted, or local big workspace), plus a quick Workspace bar & full interactive File Explorer/Editor inside the Tasks tab.

## v1.0.206 (Build 207) — Full Phase 1 & 2 CI Build Fix Merge
- Merged `OwnerVoiceModels.kt` `EnrollmentStepCheckResult` fix (`rejectionReason`, `pitchHz`, default `feedbackMessage`) together with `MyProjectsGridScreen.kt` (zero `material.icons` imports) and updated Phase 1/2 unit tests (`VoiceCatalogTest`, `GirlfriendModeConfigTest`, `PlanEntitlementEngineTest`).
- Includes complete Phase 1 (30 Gemini Live voices, 5 hyper-natural GF personas, Venom Rules priority + live reconnect, Music/YouTube strict selected app, balanced Owner Voice ID `0.54f`/`0.64f`/`0.74f`, 20-step sequential multi-command chaining, strict Venom AI brand shield) and Phase 2 (24/7 WhatsApp Bridge + local phone vault + Security Shield + Admin Sales Desk, INR Pro ₹99/Max ₹499 plans + emotional nudges + Anti-Cheat Device Lock, Voice-to-Task bridge + My Projects GridView).

## v1.0.205 (Build 206) — Material3 1.3.1 Compile Fix
- Removed `androidx.compose.material.icons.*` imports from `MyProjectsGridScreen.kt` (Compose BOM 2024.12.01 / Material3 1.3.1 does not bundle `material-icons-core` transitively).

## v1.0.204 (Build 205) — Clean CI Build & Unit Test Sync
- Fixed `MyProjectsGridScreen.kt` icon imports to use `material-icons-core` (removed unresolved `material-icons-extended` references).
- Synced unit tests (`VoiceCatalogTest`, `GirlfriendModeConfigTest`, `PlanEntitlementEngineTest`) with all 30 Gemini Live voices, 5 Girlfriend Mode personas, Pro/Max new-updates access, and 20-step Multi-Command Chaining.

## v1.0.203 (Build 204) — Phase 2 Mega Upgrade
- **WhatsApp Automation 24/7 (`WhatsAppLocalVault`, `WhatsAppSecurityShield`, `WhatsAppVoiceGateway`, `WhatsAppBridgeClient`)**:
  - Zero Firebase RTDB/Storage cost (100% local phone storage for media, chat history, and AI summaries; Spark plan safe) with 24/7 External Cloud Bridge URL support.
  - Added `delete_for_everyone`, `local_summary`, `clear_history`, optional outgoing Bot Signature, Strict Fraud/OTP/Abuse Shield with mandatory **Owner Approval Before Blocking** (`approve_block`), Pro/Max 2-account cap, and **Admin-Only Sales & License Desk** with editable INR Plans list + auto-handover at payment stage.
- **Plans (INR), Emotional Voice Nudges & Hard Anti-Cheat (`PlanEntitlementEngine`, `AntiCheatDeviceLock`, `EmotionalQuotaNudgeEngine`)**:
  - INR Plan Matrix: **Pro ₹99 / 30 Days** & **Max ₹499 / 365 Days** both receive all new updates & tools (`futureFeaturesIncluded = true`, `maxToolsPerTurn = 20`); Free Plan strictly limited to Hinglish Live Conversation with Midnight 12:00 AM IST Firebase server reset.
  - Emotional voice nudges at Free **70% used** & **1-minute peak** + Paid **<= 3 days remaining** renewal reminders.
  - Hardware fingerprint (`ANDROID_ID` + Widevine MediaDrm + Build hash) 1-Device-1-Primary-Google-Account lock + Clear-Data-proof IST usage sync + Admin 1-click Device Unbind support.
- **Voice-to-Task Master Prompt Bridge & My Projects GridView (`VenomProjectsManager`, `MyProjectsGridScreen`)**:
  - Voice collects full requirements (stack, backend, layout, features), reads quick 2-line summary for confirmation, then sends complete Master Prompt to Chat -> Tasks tab.
  - New **My Projects GridView** (`/storage/emulated/0/VenomProjects/`, customizable) supporting Websites, React/Vite apps (1-tap Run Localhost), `.apk`, `.pdf`, `.md`, `.txt`, `.csv`, `.zip` with Rename, Delete Warning Confirmation, Empty/Error states, `BackHandler` exit confirmation, Dual Local/Cloud APK build helpers, and crash-resilient `TaskResumeCheckpoint`.
- **Updated Docs**: Added `docs/PHASE2_WHATSAPP_PLANS_CODING_V203.md`.

## v1.0.202 (Build 203) — Phase 1 Mega Upgrade
- **All 30 Official Gemini Live Voices (16 Male + 14 Female)**: Expanded `VoiceCatalog.kt` with all 30 official voices (Girlfriend Mode strictly Female-only) + distinct voice previews.
- **Girlfriend Mode Upgrade (5 Human-Like Personas)**: Added `Sweet & Caring`, `Nakhreli & Playful`, `Flirty & Romantic`, `Dramatic & Possessive`, and `Chill Bestie-GF` with natural Hinglish/Hindi/English cues (`hmm`, `ooh`, `aww`, `uff`, `hatt`, `chal`, `oh`) and zero robotic tone.
- **Mode & Voices Real Fix**: Replaced invalid `"gemini-3.8-live-extended-thinking"` with `"gemini-2.5-flash-native-audio-preview-12-2025"` so every mode connects and reconnects live cleanly.
- **Venom Rules Top-Priority Memory & Instant Sync**: Fixed prompt-context gate in `SystemPromptEngine.kt` so ALL users receive Venom Rules, promoted rules to Priority #1, and added automatic Live session reconnect on rule add/toggle/delete.
- **Music & YouTube Favourite Songs + Strict Selected App**: AI now always knows your saved Favourite Song & Selected Music App; removed silent web fallback so missing selected app clearly tells you instead of opening a browser.
- **Owner Voice ID Fix (Balanced Auto-Calibrated)**: Recalibrated default threshold to `0.54f`, added `max(bestSentenceSim, centroidSim)` + F0 pitch-match bonus (`+0.06f`), 50% sliding overlap retention, and `120ms` cooldown.
- **Multi-Command Chaining (100% Honest Execution)**: Preserves exact sequential order (up to 20 tool steps/turn), adds 1 automatic retry on transient failure, separate confirmation per sensitive step, and 1 crisp honest final report with zero fake claims.
- **Strict Brand & Model Identity Shield**: Across Live Voice, Chat & Tasks tab — identifies strictly as **Venom AI** created by **Venom AI Team (by Shahid)** with zero Gemini/Google/Antigravity model leaks.
- **Updated Docs**: Added `docs/PHASE1_VOICE_AI_MULTICMD_V202.md`.

## v1.0.201 (Build 202)
- **Fixed Localhost `ERR_CONNECTION_REFUSED` & Trailing `%60` Backtick Bug**:
  - `venom_agy_bridge.mjs` now probes any localhost URL mentioned by `agy` to verify it is actually reachable; if `agy`'s temporary server exited (e.g. port 8080), Venom automatically finds `index.html` (from `file:///...`, workspace, or `/root`) and hosts it persistently on its own always-alive **`http://127.0.0.1:8788/index.html`** server!
  - Stripped markdown backticks (`` ` ``) and trailing punctuation from localhost URL extraction in both bridge and Android UI so Chrome never gets `%60`.

## v1.0.200 (Build 201)
- **Automatic Localhost Website Preview Server (`http://127.0.0.1:8788`)**: Whenever Antigravity CLI creates or edits a website/HTML game/web app (including automatic `npm install && npm run build` for Vite/Node projects), Venom AI automatically launches a live localhost server and attaches a **Live On Localhost** card in Tasks chat.
- **1-Tap Copy Link, Open Live & Stop Server**: Every hosted website card includes **Copy Link** (copies exact URL to clipboard), **Open Live** (launches in phone browser), and **Stop** server controls.

## v1.0.199 (Build 200)
- **Permanently Removed Hardcoded Non-Antigravity Models (`llama-3.3-70b-versatile`, etc.)**: Scrubbed legacy `heavyModel`/`fastModel`/`fallbackModel` auto-switching in `TaskAgentOrchestrator.kt`, `TaskAgentConfigStore.kt`, `TaskAgentModels.kt`, and `venom_agy_bridge.mjs` so long coding prompts ALWAYS use your selected live Antigravity CLI (`agy`) model.

## v1.0.198 (Build 199)
- **Fixed Blank `"Task completed."` Reply Bug**: Upgraded `parseAgyStreamObject()` in `venom_agy_bridge.mjs` with a multi-schema recursive extractor (handles Gemini `candidates/parts`, Antigravity native `response/message/data/payload`, Anthropic `content` blocks, and OpenAI `choices`) PLUS an automatic `--output-format text` safety fallback if `stream-json` ever exits 0 with empty parsed text.
- **Instant `<50ms` Sync Cache**: Added stale-while-revalidate caching to `GET /v1/status` so tapping Sync responds immediately while refreshing CLI telemetry in the background.

## v1.0.197 (Build 198)
- **Fixed `--model` vs `--effort` Conflict**: Models with embedded effort tiers (e.g., `gemini-4-hydrogen-xhigh`, `gemini-4-hydrogen-medium`) now automatically omit `--effort` in both `venom_agy_bridge.mjs` and `TaskProviderClient.kt` so `agy 1.5.30` chat & coding work immediately without `invalid model selection` errors.
- **Updated Production Docs**: Refreshed `docs/ANTIGRAVITY_CODING_ENGINE.md` with the complete verified Zero-Termux Built-In Linux Engine & Antigravity CLI architecture and HTTP API reference.

## v1.0.196 (Build 197)
- **RootFS Extraction Critical Fix (`VenomLinuxEnvManager.kt`)**: Fixed Android `/data/user/0` vs `/data/data` `canonicalPath` mismatch that caused tar.gz extraction to skip files; added full PAX (`'x'`) extended header parser (`path=` / `linkpath=`), live extraction file counter, and post-extract `usr/bin/node` verification.
- **Zero-Timeout Bridge Watchdog (`VenomBridgeService.kt` + `venom_agy_bridge.mjs`)**: Added instant `<2ms` `GET /v1/ping` health probe so watchdog never spawns 7 `agy` subprocesses on poll, deduplicated Live Engine Logs, and wired `XDG_CONFIG_HOME` / `XDG_DATA_HOME` / `NODE_EXTRA_CA_CERTS`.
- **100% Real Antigravity CLI Suite**: Added real `agy mcp add/remove`, `agy plugin install/remove`, and a Built-In Linux & `agy` CLI Command Console right inside **4. Agents, MCP, Plugins & Console** (plus fixed duplicate menu numbering).

# Venom AI v1.0.195 (Build 196) — Full Antigravity CLI Account/Agents/MCP/Plugins Studio + Full ~350 MB Linux Engine Fix

- **Fixed Built-In Engine Boot Loop (`attempt #16...`)**: Added pre-flight health checks (`RootFS`, `PRoot`, `Node 22`, `agy CLI`, `Auth`), removed `-b /sys` & `LD_PRELOAD`, added clean `env -i` + exponential backoff, and surfaced **Live Engine Diagnostics Logs** directly on Page 1 (`Antigravity Engine & Auth`).
- **Always-Visible Account & Auth Controls**: `Official Sign-In`, `Paste Auth Code / Token + Submit`, `Sign Out`, `Update CLI`, and live account email/status are now ALWAYS visible and accessible on Page 1.
- **Full Antigravity CLI Agent Features (`4. Agents, MCP & Plugins`)**: Added dedicated page wired to live `agy agents` (with `--agent` selector), `agy mcp list`, `agy plugin list`, and `agy conversations list` + `Clean Old Conversations`.
- **Full ~350–400 MB ARM64 Linux Coding Environment (`build-linux-rootfs.yml`)**: Upgraded RootFS image to include full developer toolchain (`build-essential` GCC/G++/Make, Node 22 + TypeScript + tsx + pnpm, Python 3 + pip + venv, Git, ripgrep, jq, sqlite3, openssh, and pre-installed `agy` CLI).
