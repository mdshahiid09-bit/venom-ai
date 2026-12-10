## v1.0.148 (Build 149) — Hey Venom Wake Word & Live AI Provider Fix

- **Restored Reliable "Hey Venom" Wake Word + YouTube Guard**: Restored proven Vosk `SpeechService` capture, fixed `isMusicActive` loudspeaker media pause/resume (no longer stuck paused when YouTube is paused in background), tuned Indian-English confidence thresholds (`0.55` avg / `0.40` min-word), and cleaned grammar (`hey venom` no longer split).
- **Zero Hardcoded Chat Models & Live Filtering**: Removed all hardcoded chat models across OpenRouter, Groq, Gemini, OpenAI, DeepSeek, and Custom; filters out non-chat models (`whisper`, `tts`, `guard`, `prompt-guard`, `embed`, `playai`, `orpheus`) and inactive models.
- **Per-Provider Live Model Cache & 404 Auto-Heal**: Caches fetched chat models per provider across restarts, auto-switches on stale/404 models during Fetch or Test Connection (single retry), and shows clear `401`/`403`/`404`/`429`/offline error messages.
