## v1.0.445 (Build 446) — Lean Intelligent Orchestrator (Phases O1–O3)
- Phase O1 (`ScheduledTaskRegistry.kt`): Local persistent task queue with smart dedup/in-place reschedule by `targetKey`, cancel, and reboot recovery filtering (zero Firebase dependency).
- Phase O2 (`HybridTaskScheduler.kt`): Hybrid execution router (`<15s` foreground countdown, `>=15s` `AlarmManager.setExactAndAllowWhileIdle` with honest fallback) + `ScheduledTaskAlarmReceiver` (`BOOT_COMPLETED`).
- Phase O3 (`OrchestratorRoleModules.kt`): Typed `VerifiedToolOutcome`, bounded `TaskErrorRecoveryModule` (max 2 retries), `TaskSecurityGuard`, and real-time `DeviceHardwareTruthMonitor` (`CameraManager.TorchCallback`, Battery, Volume/Ringer, DND, Wi-Fi/BT read-only, Screen/Music).

# Changelog — Venom AI (`com.venomai.free`)

## v1.0.371 (Build 372) — Persistent Session Memory, Auto-Summary & Long-Term Brain v2
- Added account-isolated **AES-256-GCM encrypted** local session store (`data/memory/SessionMemoryStore.kt`) using `kotlinx.serialization` + atomic `.tmp` rename (zero Room/KSP/KAPT).
- Added **`SessionSecretRedactor.kt`** (Rule 5 Privacy Shield) automatically redacting OTPs, verification codes, `AIza...`, `ghp_...`, `sk-...`, Bearer tokens, passwords, PINs, CVVs, and card numbers to `[REDACTED_SECRET]` before disk write or AI context injection.
- Added pure-JVM **`SessionMemoryPolicy.kt`**: Smart Memory ON for all plans (`FREE`: 7-day unpinned retention with pinned facts/sessions preserved; `PRO`, `MAX`, and canonical `Admin`: Unlimited), strict account isolation, keyword search, and token-budgeted `buildCompactRecallContext` (`<= 1,800` chars) ordered `[PINNED CORE FACTS]` → `[RECENT SESSION RECAP]` → `[ACTIVE SESSION ROLLING SUMMARY]`.
- Added **`SessionSummaryEngine.kt`** with live rolling summary every `6` turns, atomic once-per-session finalization on sleep/close/disconnect/background, and deterministic offline fallback summarizer.
- Wired `search_past_sessions` in `DeviceToolsExecutor.kt`, compact recall injection in `VenomViewModelVoiceAndChat.kt` and `WakeWordForegroundService.kt`, and added Smoked Obsidian Glass **`SessionMemoryViewerSection.kt`** (`Saved Facts | Session History` tabs in Smart Memories) with confirm-gated Delete / Clear All dialogs.
- Added pure-JVM unit tests in `SessionMemoryTest.kt` (6 tests).

## v1.0.369 (Build 370) — Task Queue Foundation (Step 1)
- Added **`task_queue_gateway`** (Tool #97, included in Compact Live Set) with actions: `queue_add`, `queue_status`, `queue_pause`, `queue_resume`, `queue_skip`, `queue_cancel`.
- Added internal **`queue_step_router`** (`QueueStepRouter.kt`) mapping strictly to real read-only tools in `DeviceToolsExecutor`: `get_battery`, `get_device_info`, `get_storage_info`, `get_network_info`, `smart_thermal_cooling_guard`.
- Persisted queue state atomically via `kotlinx.serialization` JSON (`filesDir/task_queues.json`) with `WorkManager` (`TaskQueueWorker`) execution — zero Room/KSP/KAPT dependencies added.
- Enforced single-source tier limits (`FREE=2`, `PRO=10`, `MAX=20`, canonical verified `Admin=Unlimited`), continue-on-failure semantics, and risky-step blocking (`BLOCKED_PENDING_CONFIRM`, `"confirm gate not yet enabled"`).
- Exposed read-only `taskQueueSummaryFlow` inside `JarvisHudRepository` for floating HUD mini list consumption.
- Added pure-JVM `TaskQueuePolicyTest` (9 unit tests) covering limits, rejection, continue-on-failure, risky steps, pause/resume, cancel, skip, unknown step, and empty queue.
