# Venom AI — Backup & Restore (`.json`)

## Overview
Starting in **v1.0.165 (Build 166)**, Venom AI provides a dedicated, **100% FREE** **Backup & Restore** screen accessible from both **Menu Hub** and **Settings**.

## What Is Included (100% Real Device Data)
1. **Memories** (`MemoryStore` — all saved manual & AI memories with categories and timestamps).
2. **Conversations** (`SecurePreferences` — full Text Chat and Live Voice transcript history).
3. **Favourite Contacts** (`FavoriteContactsRepository` — saved names, phone/WhatsApp numbers, nicknames, relationships, labels, and per-contact AI rules).

## Strictly Excluded Sensitive Data (Safe for Google Drive & WhatsApp)
Backup `.json` files **NEVER** contain:
- **API keys** (Gemini Live / Chat Vision / Task Agent / Admin keys)
- **License / subscription tokens**
- **Owner Voice Print embeddings**

Because zero secrets or biometric templates are exported, backup `.json` files are safe to save to Google Drive or share over WhatsApp to another phone.

## Backup File Format (`.json` Envelope v1 + SHA-256)
- Default filename: `venom-ai-backup-YYYYMMDD-HHmmss.json`
- MIME type: `application/json`
- Structure:
  - `app`: `"venom_ai"`
  - `format`: `"venom_ai_backup_json"`
  - `schemaVersion`: `1`
  - `appVersionName`: Current app version
  - `exportedAtMs`: Epoch timestamp
  - `excludedSensitiveData`: `["api_keys", "license", "voice_print"]`
  - `sha256`: Hex SHA-256 digest of the canonical `payload` JSON
  - `payload`: `{ memories, conversations, favoriteContacts }`

## Export Options
- **Save backup file**: Uses Android Storage Access Framework (`CreateDocument("application/json")`) so the user can save directly to Downloads, internal storage, or Google Drive.
- **Share backup file**: Writes the `.json` file to `cacheDir/backups/` and shares it via `FileProvider` (`${applicationId}.fileprovider`) to WhatsApp, Google Drive, Telegram, or another device.

## Restore Guarantees (Merge-Only, Idempotent, `.json`-Only)
- **Strict `.json` Only**: Rejects non-`.json` files, empty files, malformed JSON, wrong-app JSON, unsupported schema versions, and SHA-256 checksum mismatches with real, descriptive error states.
- **Merge-Only**: Existing Memories, Conversations, and Favourite Contacts on the target phone are **never deleted**.
- **Idempotent**: Importing the exact same `.json` file multiple times produces **zero duplicates** (deduplicated by `id`, normalized text/fingerprint, and phone trailing digits).
- **Selective Checkboxes + Preview**: Before restoring, the screen displays real counts (*New* vs *Already Present*) for each category with 3 checkboxes (*Memories*, *Conversations*, *Favourite Contacts*).
- **Full-Screen Animated Real-Progress Restore**: Tapping **Restore Now** launches a full-screen orbital progress animation driven by the live 5-stage coroutine pipeline (*Validating JSON & SHA-256 → Merging Memories → Merging Conversations → Merging Favourite Contacts → Committing & Syncing State*), ending on a real summary card or real error recovery view.
