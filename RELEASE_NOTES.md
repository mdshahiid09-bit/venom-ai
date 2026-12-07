## What's New in Venom AI v1.0.51

### Accurate Hindi, Hinglish & English Speech Recognition Fix
- **Unclipped Opening Words & Soft Consonants (`LiveAudioEngine.kt`):** Stopped idle-listening silence gating from chopping opening syllables (such as `"Solar"` in `"Solar system ke baare mein batao"`), streaming continuous hardware-AEC/NS audio directly to Gemini Live's multilingual ASR while keeping active-playback cough/noise false-interruption protection 100% intact.
- **160ms VAD Prefix Padding (`GeminiLiveClient.kt`):** Increased `prefixPaddingMs` to `160ms` so the start of every Hindi, Hinglish, and English phrase is captured cleanly.
- **Multilingual Code-Switching & Clarification (`SystemPromptEngine.kt`):** Improved Hindi/Hinglish/English comprehension and instructed Venom AI to ask a brief clarification on unclear audio rather than guessing an unrelated answer.
