# Venom AI `v1.0.167` (Build `168`) — 7-Module Modular Expansion

All 7 systems were implemented in dedicated modular packages with **zero modifications** to Firebase logic, WhatsApp automation, Paid Plan Security Hardening, Backup & Restore (`v1.0.165`), Voice Guardian (`v1.0.166`), Global Instructions, or the legacy Girlfriend Mode screen.

---

## 1. Mode & Voices (`com.venomai.free.modes`)
- **Normal Mode Presets:**
  - **Venom Swift** (*Sabse tez*) -> `gemini-3.1-flash-live-preview`
  - **Venom Soul** (*Thoda dheema, asli emotions*) -> `gemini-2.5-flash-native-audio-preview-12-2025`
  - **Venom** (*Tez dimaag*) -> `gemini-3.8-live-extended-thinking`
- **Advanced Agentic Mode:** Multi-step planning, tool chaining, Home floating live step pill toggle, and **Smart Confirmation Guard** for sensitive actions.
- **Voices List:** Tap any voice in `VoiceCatalog` to hear a real on-device spoken preview (`VoicePreviewPlayer`), then tap **Apply Mode & Voice**.

## 2. Venom Rules (`com.venomai.free.rules`)
- Dedicated Menu Hub screen (legacy `GlobalInstructionsScreen` untouched).
- Empty state: *"Abhi koi rules nahi — Venom apne default par chal rahi hai."*
- **Voice Auto-Save:** Saying *"ab se hamesha..."* automatically saves/merges the rule with toast feedback.
- **Session Control:** Clear next-session banner + 1-tap **Restart Venom Session Now**.
- **Safety Invariant:** Rules can never bypass Android permissions or safety checks.

## 3. Music & YouTube (`com.venomai.free.media`)
- Default player selector (**YT Music**, **Spotify**, **YouTube**) + **Favourite Song** with real Android `MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH` + clean web fallback if the app is not installed.
- **YouTube Channel (`@yourchannel`) + Data API Key** with live YouTube Data API v3 verification (`channels?part=snippet,statistics&forHandle=...` + latest video fetch).

## 4. Comms & Social Studio (`com.venomai.free.comms`)
- **Email (Direct TLS SMTP):** Pure-Kotlin raw `SSLSocket` (465) & `STARTTLS` (587) SMTP engine with auto-host resolution for Gmail, Outlook, Yahoo, Zoho, and iCloud + optional custom host/port. Refuses plaintext authentication if TLS is unavailable. Includes **Check Connection**, **Send Test to Self**, Delete, Signature, and `mailto:` fallback.
- **Messages Alerts:** Bridged cleanly into `VenomNotificationListenerService`. Enforces **3.5s silence gap** (never interrupts speech), *"mat batao"* persistent OFF, app picker, skips silent/ongoing/calls/group summaries/Venom's own, redacts OTP digits while announcing OTP arrival, and limits to **3 alerts/min per app**.
- **Social Media Studio:** Optional `@your_name` watermark (blank = no watermark), **Instagram / Facebook** default platform, **9:16 (1080×1920) Canvas Daily Story** poster generator, **PrivacyTopicFilter** (strictly blocks names, family, money, health, schedule; extracts only a safe 1-word interest topic), WorkManager scheduler, and honest status reporting (unposted items are never marked "posted").

## 5. Secret Settings (`com.venomai.free.secret`)
- Dedicated Menu Hub screen (legacy `GirlfriendModeScreen` untouched).
- **Custom Name** + **4 Personality Vibes** (`Soft & Caring`, `Playful & Teasing`, `Deep & Mature`, `Bold & Expressive`) + **Dynamic Mood Engine** (`HumanEmotionEngine`).
- **3 Levels:** `Friendly` (Free), `Romantic` (Free), `Intense (18+)` (Pro/Max plan gate + 18+ age + 2 explicit confirmations).
- UI-only next-session apply (cannot be switched via voice), strict non-explicit/non-pornographic safety boundaries, and automatic minor-protection downgrade to **Friendly**.

## 6. AppLock & Privacy (`com.venomai.free.applock`)
- 4–6 digit salted SHA-256 PIN + **Fake Decoy PIN** (clean empty `DecoyDashboardOverlay`), native Android `BiometricPrompt` (Fingerprint & Face), **Voice Guardian Voice Unlock**, **FLAG_SECURE** screenshot/Recents shield, **Auto-Lock Timer**, **5-try 30s lockout**, and **Per-Section Lock** toggles.

## 7. Event Triggers (`com.venomai.free.triggers`)
- Real system `BroadcastReceiver` for Battery (`<=20%`, `100%`, charger plug/unplug), Bluetooth, Headphones, and Wi-Fi events.
- 1-Tap Pre-built Templates + Custom Rule Builder + **Quiet Hours** + **Cooldown Guard** + **Live Timestamped Trigger History Log**.
