# Venom AI — 100% Free 24/7 WhatsApp Automation Guide (Part 1: Bridge Server)

This document covers the **100% Free, 100% Real** backend bridge for Venom AI WhatsApp Automation. Zero paid hosting, zero hardcoded AI models, and zero modifications to existing Android app code in Part 1.

## 100% Free 24/7 Stack
- **Database**: MongoDB Atlas Free **M0** (512 MB) — stores Baileys multi-device auth state (survives restarts), accounts, smart rules, long-term contact memories, CRM leads, scheduled broadcasts, and 7-day auto-pruning logs.
- **Bridge Server**: Render **Free Tier** Web Service (`whatsapp-bridge/`, Node.js + `@whiskeysockets/baileys` + Express) — 750 free hours/month fits 1 service running 24/7.
- **24/7 Keep-Alive**: **Cron-job.org** (Free) — pings `GET https://<your-render-url>/health` every 5 minutes so Render Free does not sleep.
- **AI Replies**: User's own free **Groq**, **Gemini**, or **OpenRouter** API key with live-fetched models (zero hardcoded models + automatic 404 auto-heal).

---

## Step 1: Create Free MongoDB Atlas M0 Database
1. Go to [MongoDB Atlas](https://www.mongodb.com/cloud/atlas) and sign in.
2. Create a new **M0 Free** cluster (AWS Mumbai `ap-south-1` recommended for India).
3. Under **Database Access**, create a database user (e.g. `venom_bridge`) with a strong password.
4. Under **Network Access**, click **Add IP Address** → **Allow Access from Anywhere** (`0.0.0.0/0`) so Render Free can connect.
5. Click **Connect → Drivers → Node.js** and copy your connection string:
   ```
   mongodb+srv://<username>:<password>@cluster0.xxxxx.mongodb.net/?retryWrites=true&w=majority&appName=VenomWhatsApp
   ```

---

## Step 2: Deploy `whatsapp-bridge/` on Render Free Tier
1. Push this repository to GitHub (your `whatsapp-bridge/` folder is already Render-ready with `render.yaml`).
2. Go to [Render Dashboard](https://dashboard.render.com) → **New + → Web Service** → connect `mdshahiid09-bit/venom-ai`.
3. Configure:
   - **Name**: `venom-whatsapp-bridge`
   - **Root Directory**: `whatsapp-bridge`
   - **Runtime**: `Node`
   - **Build Command**: `npm install --omit=dev`
   - **Start Command**: `npm start`
   - **Instance Type**: `Free`
4. Add **Environment Variables**:
   - `NODE_VERSION` = `20`
   - `MONGODB_URI` = `<your MongoDB Atlas M0 URI>`
   - `MONGODB_DB_NAME` = `venom_whatsapp_bridge`
   - `BRIDGE_AUTH_TOKEN` = `<generate a strong random secret for Android app>`
   - `OWNER_ADMIN_TOKEN` = `<generate a separate strong secret for Owner Admin Panel>`
   - `DEFAULT_TIMEZONE` = `Asia/Kolkata`
5. Click **Create Web Service** and wait until logs show:
   `Connected to MongoDB Atlas` and `Venom WhatsApp Bridge listening`.

---

## Step 3: Enable 24/7 Keep-Alive with Cron-job.org (Free)
1. Go to [cron-job.org](https://cron-job.org) and create a free account.
2. Click **Create Cronjob**:
   - **Title**: `Venom WhatsApp Bridge Keep-Alive`
   - **URL**: `https://<your-render-service>.onrender.com/health`
   - **Schedule**: Every **5 minutes**
3. Save & enable. Your bridge will now stay awake 24/7 on Render Free.

---

## Step 4: Live Verification Tests (Test Part 1 Before Part 2)

Replace `<BRIDGE_URL>`, `<BRIDGE_AUTH_TOKEN>`, and `<OWNER_ADMIN_TOKEN>` with your values:

### 1. Health Check (Public)
```bash
curl -s https://<BRIDGE_URL>/health
```
Expected: `{"ok":true,"service":"venom-whatsapp-bridge","status":"alive","dbConnected":true,...}`

### 2. Generate Real 8-Digit WhatsApp Pairing Code
```bash
curl -s -X POST https://<BRIDGE_URL>/api/accounts/pair \
  -H "Authorization: Bearer <BRIDGE_AUTH_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "userId": "owner_test",
    "label": "My Personal WhatsApp",
    "phoneNumber": "91XXXXXXXXXX",
    "plan": "MAX"
  }'
```
Expected: Returns `accountId` and `pairingCode` (e.g. `ABCD-1234`).
Open **WhatsApp → Settings → Linked Devices → Link a Device → Link with phone number instead** and enter the 8-digit code.

### 3. Verify Online Status
```bash
curl -s https://<BRIDGE_URL>/api/accounts/<accountId>/status \
  -H "Authorization: Bearer <BRIDGE_AUTH_TOKEN>"
```
Expected: `"status": "ONLINE"`.

### 4. Test Real-Time Owner Admin Toggle Control
```bash
# View real-time global toggles
curl -s https://<BRIDGE_URL>/api/admin/toggles \
  -H "Authorization: Bearer <OWNER_ADMIN_TOKEN>"

# Toggle any feature ON/OFF in real time (e.g. disable aiAutoReply globally)
curl -s -X PATCH https://<BRIDGE_URL>/api/admin/toggles \
  -H "Authorization: Bearer <OWNER_ADMIN_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"killSwitch": false, "featureToggles": {"aiAutoReply": true, "smartRules": true, "liveVoiceAndTranscriptSend": true}}'
```

---

## Real-Time Owner Admin Panel Endpoints (Ready for Part 4 UI)
- `GET /api/admin/overview` — Live uptime, active sessions, global config, all accounts + anti-ban health, and recent logs.
- `GET /api/admin/stream` — Server-Sent Events (SSE) real-time push stream for toggle & account status updates.
- `GET /api/admin/toggles` & `PATCH /api/admin/toggles` — Real-time global Kill-Switch and per-feature toggles (`pairingEnabled`, `aiAutoReply`, `smartRules`, `contactMemory`, `humanHandover`, `schedulerBroadcast`, `crmTracking`, `liveVoiceAndTranscriptSend`).
- `PATCH /api/admin/accounts/:accountId/toggles` — Real-time per-account pause/resume and feature toggle overrides.
- `PATCH /api/admin/limits` — Update per-plan account limits (`FREE`, `PRO`, `MAX`) and global anti-ban rate limits.
- `POST /api/admin/accounts/:accountId/force-disconnect` — Immediately disconnect and wipe session auth state.

---

## Anti-Ban Safety Rules
- Never spam unknown numbers with rapid bulk broadcasts.
- Keep `maxPerMinute <= 6` and `maxPerDay <= 150` for normal personal/business accounts.
- Keep `minDelaySec >= 12` and `maxDelaySec >= 25` for scheduled broadcasts.
- Always keep **Smart Human Handover** enabled so AI pauses automatically whenever you reply manually.


---

## Part 2: Android App UI Guide (`v1.0.151` — Pairing Hub & Live Logs)

Part 2 adds the isolated `com.venomai.free.whatsapp.*` package to the Venom AI Android app without modifying Wake Word, Task Agent, or Live Voice.

### Where to Open It in Venom AI
`Settings → Automations and Management → WhatsApp Automation`

### Step-by-Step Setup Inside the App
1. **Configure Bridge Connection**:
   - Tap **Bridge Setup** at the top of the WhatsApp Automation screen.
   - Enter your **Render Free Bridge URL** (e.g. `https://venom-whatsapp-bridge.onrender.com`).
   - Enter your **Bridge Auth Token** (`BRIDGE_AUTH_TOKEN` from Render Environment Variables).
   - Tap **Save & Test Bridge** — wait for the green status: `Bridge Online • MongoDB Connected`.
2. **Link Your WhatsApp Account (8-Digit Code, No QR Required)**:
   - Enter an **Account Label** (e.g. `Personal` or `Business Support`).
   - Enter your **WhatsApp Number with Country Code** (digits only, e.g. `919876543210`).
   - Tap **Generate 8-Digit Pairing Code**.
   - Tap **Copy Code**, then tap **Open WhatsApp**.
   - In WhatsApp, go to **Settings → Linked Devices → Link a Device → Link with phone number instead**, paste the 8-digit code, and confirm.
   - Return to Venom AI — the app automatically polls every 3 seconds and flips your account to **ONLINE**.
3. **Verify Real Sending & Live Logs**:
   - Tap **Test Send** on your connected account card to send a real WhatsApp message.
   - Switch to the **Live Logs & Health** tab to inspect your **Anti-Ban Health Score (0–100)**, per-minute/daily message usage, and real-time event feed.
4. **Controls Available in Part 2**:
   - **Master Automation Switch**: Globally enable/pause all your connected accounts.
   - **Per-Account Switch, Pause / Resume, Logout**: Instant control over individual sessions.
   - **Owner Admin Kill-Switch Banner**: Automatically displays if the Owner Admin turns ON the global kill-switch from the Admin Panel.

### Roadmap Status
- **Part 1 (Completed)**: 100% Free Node.js + Baileys Bridge (`whatsapp-bridge/`) + MongoDB Atlas Free M0 + Real-Time Admin Toggle APIs.
- **Part 2 (Completed — `v1.0.151`)**: Android Core Bridge Client + Global Master Toggle + Screen 1 (Connected Accounts & 8-Digit Pairing Hub) + Screen 9 (Live Activity Logs & Anti-Ban Health).
- **Part 3 (Next after Part 2 test report)**: Screens 2–8 (AI Instructions & Persona Studio, Smart Rules Engine, Long-Term Contact Memory Manager, Scheduler & Safe Bulk Broadcast, Smart Human Handover, Contact Whitelist/Blacklist & Group Filter, Lead/Order CRM Tracker).
- **Part 4 (Final)**: Live Voice & Transcript `whatsapp_automation_gateway` tool + Standalone Owner Admin Panel Real-Time Toggle UI (`admin-panel-whatsapp/`).
