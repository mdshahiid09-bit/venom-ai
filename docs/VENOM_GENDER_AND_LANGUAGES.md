# Venom AI — Venom's Gender & 108+ Languages Engine (`v1.0.160`)

**Version:** `v1.0.160` (`versionCode = 161`)  
**Availability:** **100% FREE across all plans (`FREE`, `PRO`, `MAX`)**  
**Screen Location:** Menu Hub → **Identity & Language Studio** and Settings → **Identity & Language Studio**

---

## 1. Venom's Gender (`Male` / `Female`)

Controls how **Venom A.I.** refers to itself grammatically and vocally across Live Voice and Text Chat:

| Option | Stored Value | Self-Grammar Behavior | Default Matching Voice |
|---|---|---|---|
| **Male Venom** | `MALE` | Masculine self-grammar (e.g., *"Main aapki madad kar raha hoon"*, *"Maine check kar liya hai"*). | `Fenrir` (verified Gemini Live Male voice) |
| **Female Venom** | `FEMALE` | Feminine self-grammar (e.g., *"Main aapki madad kar rahi hoon"*, *"Main abhi bata rahi hoon"*). | `Aoede` (verified Gemini Live Female voice) |

### Auto-Switch Matching Voice Toggle
- **ON (Default):** Switching Venom's Gender automatically selects a matching verified Male (`Fenrir`) or Female (`Aoede`) Gemini Live voice (while respecting plan entitlements if restricted).
- **OFF (Manual):** Switching Venom's Gender updates only Venom's grammatical persona and speaking style, keeping your manually chosen Voice Studio voice untouched.

---

## 2. 108+ Languages Engine & Default Hinglish

- **Default Language:** **`Hinglish` (`hi-IN`)** — natural Roman Hindi + English conversation.
- **Catalog (`VenomLanguageCatalog` in `IdentityLanguageModels.kt`):** **108 curated languages** across:
  - **Indian & South Asian (24):** Hinglish (Default), Hindi, Urdu, Bengali, Marathi, Telugu, Tamil, Gujarati, Kannada, Malayalam, Punjabi, Odia, Assamese, Maithili, Bhojpuri, Rajasthani, Kashmiri, Sindhi, Konkani, Manipuri, Nepali, Sinhala, Sanskrit, Santali.
  - **Asian, European, Middle Eastern, African & Global (84):** English (India/US/UK/AU), Arabic, Persian, Turkish, Hebrew, Spanish, Portuguese, French, German, Italian, Russian, Japanese, Korean, Mandarin, Cantonese, Thai, Vietnamese, Indonesian, Malay, Filipino, Swahili, and 60+ more.
- **Understand & Auto-Reply in 100+ Languages Toggle (`understandAllLanguages`):**
  - When **ON (Default)**, Venom A.I. understands speech and text in **100+ languages** and automatically adapts to whichever language the user speaks, falling back to the user's chosen default language (`Hinglish`).
  - When **OFF**, Venom A.I. stays strictly in the user's selected preferred language.
- **Search & Region Filter UI:** Instant search by English name, native script name, or BCP-47 code, plus region filter chips.

---

## 3. Choose & Apply + Live Voice Refresh

1. Select **User's Gender**, **Venom's Gender**, optional **Auto-Switch Voice**, and **Preferred Language** (default `Hinglish`).
2. Tap **Choose & Apply**.
3. `VenomViewModel.applyIdentityAndLanguageSettings(...)` saves all settings atomically via `SecurePreferences` and immediately refreshes any active Gemini Live Voice session so the updated gender, voice, and language apply on the very next spoken turn.
4. **Voice/Chat Commands:** Users can also say *"Meri language Japanese karo"* or *"Hinglish set karo"* via the upgraded `change_language` tool (supporting all 108+ languages).
