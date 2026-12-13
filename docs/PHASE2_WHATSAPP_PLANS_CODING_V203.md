# Venom AI v1.0.203 (Build 204) — Phase 2: WhatsApp Automation 24/7, Plans/INR/Anti-Cheat & Coding Studio

## 1. WhatsApp Automation 24/7 (Zero RTDB Cost, Spark Plan Safe)
- **Files:** `WhatsAppLocalVault.kt`, `WhatsAppVoiceGateway.kt`, `WhatsAppBridgeClient.kt`
- **External Cloud Bridge URL:** Runs 24/7 even when the phone is switched off; all chats, downloaded images/videos/files, history, and AI summaries are stored **100% locally on phone storage** (`VenomWhatsApp/media/{images,videos,files}`) with **zero Firebase RTDB/Storage usage**.
- **Plan Tiers & Limits:**
  - **Free Plan:** Locked.
  - **Pro & Max Plan:** Up to **2 Linked WhatsApp Accounts** free (`WhatsAppLocalVault.PRO_MAX_LINKED_ACCOUNT_LIMIT = 2`), real 8-digit pairing code, Test Device verification, real-time offline detection, optional outgoing Bot Signature, local chat summaries + history clear.
  - **Admin-Only Exclusive:** Unlimited accounts, Messenger-style manual chat UI, and **Admin License & Plan Sales Desk** (`AdminSalesDeskConfig`) with editable INR Plans/Benefits message list + automatic AI pause & payment handover alert to Admin.
- **Voice & Multi-Command Actions:**
  - `send_message` (auto-applies optional bot signature & updates local summary)
  - `delete_message` / `delete_for_everyone` (requires explicit `confirmed=true` per sensitive-step rule)
  - `local_summary` / `clear_history`
  - `approve_block` (Strict Shield `WhatsAppSecurityShield` handles money/OTP/fraud safely and summarizes abuse to Owner, **never auto-blocking without Owner approval**).

## 2. Plans (INR), Emotional Nudges & Hard Anti-Cheat Security
- **Files:** `PlanEntitlementEngine.kt`, `AntiCheatDeviceLock.kt`, `EmotionalQuotaNudgeEngine.kt`, `SystemPromptEngine.kt`, `VenomViewModel.kt`
- **INR Pricing & Entitlements:**
  - **Free Plan (Lifetime):** Venom Live conversation ONLY (Hinglish, BYOK Gemini key, Live Models & Speed Engine), zero tools/commands, Admin-configurable daily limit with **Midnight 12:00 AM IST** server-time reset (phone clock cheat blocked).
  - **Pro Plan (₹99 / 1 Month — 30 Days)** & **Max Plan (₹499 / 1 Year — 365 Days):** Full access to all tools/features/automations/coding/WhatsApp (2 accounts) + **both Pro and Max receive all new updates & tools** (`futureFeaturesIncluded = true`), `maxToolsPerTurn = 20`, strict auto-downgrade to Free on expiry.
- **Emotional Voice Nudges (`EmotionalQuotaNudgeEngine`):**
  - Free **70% used** (e.g., 3 min left of 10 min) & **Peak 1 min left** (`<= 60s`): warm emotional Hinglish nudge inviting license activation.
  - Paid Pro/Max **<= 3 days remaining**: warm renewal reminder during conversation.
- **Hard Anti-Cheat (`AntiCheatDeviceLock`):**
  - Hardware fingerprint (`SHA-256(ANDROID_ID + Widevine MediaDrm ID + Build hardware)`) survives Clear Data / Clear Cache / reinstall.
  - Enforces **1-Device = 1-Primary-Google-Account** binding with Admin Panel 1-click Device Unbind support.
  - Clear-Data-proof `mergeClearDataProofUsageSeconds()` merges `max(local, server)` for the authoritative IST date key.

## 3. Voice-to-Task Master Prompt Bridge, My Projects GridView & Coding Studio
- **Files:** `VenomProjectsManager.kt`, `MyProjectsGridScreen.kt`, `SystemPromptEngine.kt`
- **Voice-to-Task Protocol:** Venom AI collects full requirements (stack recommendation React/Vite/HTML, backend yes/no, Mobile/Tablet/Desktop/Responsive layout, features), reads a **quick 2-line summary & asks confirmation**, then dispatches a complete Master Prompt to Chat → Tasks tab.
- **My Projects GridView (`MyProjectsGridScreen.kt`):** Default `/storage/emulated/0/VenomProjects/` (customizable in Settings), displays websites, React/Vite apps, `.apk`, `.pdf`, `.md`, `.txt`, `.csv`, `.zip` with **Run Localhost** button, **Rename**, **Permanent Delete Warning + Confirmation**, **Empty State**, **Error State**, and **`BackHandler` Exit Confirmation**.
- **Dual Android APK Build & Crash-Resume:** Supports both Local Linux JDK/Gradle APK build and GitHub Actions Cloud APK build, plus persistent `TaskResumeCheckpoint` so tasks survive app close, crashes, or phone reboot.
