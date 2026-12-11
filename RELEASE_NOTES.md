# Release Notes — Venom Ai v1.0.152

## What's Fixed (WhatsApp Automation — Strict Real Verification, Empty & Error States)
- **Zero Fake/Dummy Bridge Acceptance**: `Verify & Connect` now strictly validates URL format, rejects placeholder/demo URLs or short tokens, verifies `service == "venom-whatsapp-bridge"` + `dbConnected == true` on `/health`, AND verifies the exact `BRIDGE_AUTH_TOKEN` via authenticated `/api/accounts` before saving or unlocking the screen.
- **Real Error States**: Wrong URLs, non-Venom servers, disconnected MongoDB Atlas, or wrong Auth Tokens (`HTTP 401`) now keep the Bridge Setup card open, clear stale data, and display the exact real error banner.
- **Real Empty & Locked States**: Removed default `100/100 HEALTHY` dummy metrics when unverified or when no account is linked; pairing and live logs stay cleanly locked behind real bridge verification.
- **Unit Tests**: Added `WhatsAppBridgeValidationTest` verifying strict input & health-gate checks.
