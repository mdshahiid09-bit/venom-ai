## v1.0.149 (Build 150) — Live Image/Video Models & Auto-Heal Fix

- **Zero Hardcoded Image/Video Models**: Removed retired `imagen-3.0-generate-002` and `veo-2.0-generate-001` defaults across `ImageGenProvider` & `VideoGenProvider`.
- **Fetch Live Image & Video Models + 404 Auto-Heal**: Added live model fetching in **Task Settings → 2. Image & Video Generation** (Gemini/Imagen, OpenRouter/Flux, OpenAI, Custom, and Google Veo) plus automatic 1-retry 404 auto-heal in Tasks tab image generation (`:predict` for Imagen and `:generateContent` with `responseModalities: ["TEXT", "IMAGE"]` for Gemini image models, plus OpenRouter `chat/completions` image modalities).
- **Wake Word Passing Baseline Documented**: Saved `docs/WAKE_WORD_PASS.md` locking the verified passing Hey Venom wake word configuration.
