## v1.0.146 (Build 147) — Smart AI Provider Vault & Vertex Express Fix

- **Smart Provider Key Auto-Detection & Isolation**: Automatically detects key prefixes (`sk-or-` → OpenRouter, `gsk_` → Groq, `AIza`/`AQ.` → Google Gemini, `sk-proj-` → OpenAI), prevents legacy keys from leaking across providers, and auto-migrates or offers 1-tap Move for mismatched keys.
- **Google Gemini `AQ.` Vertex AI Express Mode Support**: Automatically retries `AQ.`-prefixed Google keys against Vertex AI Express Mode (`aiplatform.googleapis.com/v1` + `v1beta1`) when AI Studio rejects them with HTTP 401/403, plus curated Vertex model catalog fallback.
- **Transcript Chat Models Settings Screen**: Dedicated settings screen for Transcript text-chat primary & fallback models (retired Gemini 2.0 Flash Lite 404 permanently removed).
- **Auto-Fresh Release Notes**: Workflow now checks that `RELEASE_NOTES.md` matches the current tag before using it, falling back to live `git log` so **What's New** never shows stale release notes again.
