# Venom AI — Live Admin-Configured Free Tier Sync for AI Memory (`v1.0.159`)

**Version:** `v1.0.159` (`versionCode = 160`)  
**Date:** 2026-12-11

---

## 1. Problem Fixed

Previously, `SystemPromptEngine.kt` had a hardcoded `"1h/day voice chat"` description in the Free plan breakdown. Even when the Owner updated `/public/free_plan_policy/dailyVoiceMinutes` in the Admin Panel (for example, setting `180` minutes = **3 hours/day**, or unlocking Free Tools / Free Girlfriend Mode), the AI still told users *"1 hour/day"* instead of remembering the live Admin-configured allowance.

---

## 2. Live Data Flow (Admin Panel → AI Brain)

1. **Owner Admin Panel (`venom-ai-admin`)** updates `/public/free_plan_policy` in Firebase Realtime Database (`venom-ai-pro`):
   - `dailyVoiceMinutes` (e.g. `180` → `3h/day`)
   - `allowToolsOnFree` (`true` / `false`)
   - `allowPremiumFeaturesOnFree` (`true` / `false`)
   - `allowGirlfriendModeOnFree` (`true` / `false`)
   - `freeGirlfriendDailyMinutes` (e.g. `15`, `30`, etc.)
   - `lockMessage` (custom lock notice)
2. **Android App RTDB Listener** updates `uiState.rtdbState.snapshot.freePlanPolicy` in real time.
3. **`PlanEntitlementEngine.resolve(...)`** enforces the exact daily limit (`dailyVoiceSecondsLimit = dailyVoiceMinutes * 60`) and feature gates.
4. **`SystemPromptEngine.assemble(...)`** injects a live `[LIVE ADMIN-CONFIGURED FREE PLAN POLICY — AUTHORITATIVE]` block directly into both **Gemini Live Voice** (`GeminiLiveClient.kt`) and **Text Chat** (`AIBrain.kt` / `VenomViewModel.kt`):
   - Formats `dailyVoiceMinutes` dynamically via `PlanEntitlementEngine.formatMinutesShort(...)` (e.g. `180` → `3h/day (180 minutes/day)`).
   - Injects exact live Free Tools, Free Premium Features, Free Girlfriend Mode allowance, and Screen Vision Glow Studio (`20 FREE Styles`) status.
   - Explicitly instructs Venom AI to **always quote the live Admin-configured limit** and never hardcode `"1h/day"`.

---

## 3. Automated & Manual Verification

- **Unit Test (`EntitlementSecurityTest.kt`):** `adminConfiguredFreeTierPolicyIsDynamicallyInjectedIntoAiPrompt` verifies that setting `dailyVoiceMinutes = 180` injects `"3h/day (180 minutes/day)"` into the system prompt and removes any stale `"1h/day"` text.
- **Manual Test on Device:**
  1. Set `dailyVoiceMinutes = 180` (3 hours) in Admin Panel → `/public/free_plan_policy`.
  2. Open Venom AI (Voice or Text Chat) and ask: *"Free plan mein mujhe roz kitna time aur kya-kya milta hai?"*
  3. Verify Venom AI accurately answers **3 hours/day (180 minutes)** and matches whatever toggles are enabled in the Admin Panel.
