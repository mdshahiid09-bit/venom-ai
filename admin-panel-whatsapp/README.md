# Venom AI — Owner Admin Panel (WhatsApp Automation Control)

Standalone real-time control panel for managing the 24/7 Venom WhatsApp Bridge (`whatsapp-bridge/`) without touching the end-user Android app.

## Features
- **Live Bridge Health Check** (`/health` — verifies `service == "venom-whatsapp-bridge"` & `dbConnected == true`)
- **Global Kill-Switch** (`POST /api/admin/kill-switch`) — instantly pauses/resumes all automation globally
- **8 Real-Time Feature Toggles** (`PATCH /api/admin/toggles`) — Pairing, AI Auto-Reply, Smart Rules, Contact Memory, Human Handover, Scheduler, CRM, and Live Voice & Transcript Send
- **Per-Plan & Anti-Ban Limits** (`PATCH /api/admin/limits`)
- **Live Connected Accounts Monitor + 1-Tap Force Disconnect** (`GET /api/admin/overview`, `POST /api/admin/accounts/:id/force-disconnect`)

## Quick Start
Open `admin-panel-whatsapp/index.html` in any browser (or serve it via `npx serve admin-panel-whatsapp` / Firebase Hosting), enter your Render Bridge URL (`https://venom-ai-1.onrender.com`) and `OWNER_ADMIN_TOKEN`, and click **Connect & Load Live Overview**.
