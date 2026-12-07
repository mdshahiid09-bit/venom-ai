## What's New in Venom AI v1.0.41

### Exact Real-Time Clock Fix
- **Fresh Live Time Every Query (`DeviceToolsExecutor.kt` + `AIToolOrchestrator.kt`):** `get_time` now reads `System.currentTimeMillis()` with explicit `TimeZone.getDefault()` down to the second, and live read-only status tools (`get_time`, `get_battery`, etc.) are no longer blocked across turns by the anti-loop counter.
- **Zero Stale Time Reuse (`VenomViewModel.kt` + `SystemPromptEngine.kt`):** Prevented old `get_time` results from being cached in `conversationContext` and instructed Gemini Live to call `get_time` fresh on every time question.
