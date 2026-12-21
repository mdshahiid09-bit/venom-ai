# Changelog — Venom AI (`com.venomai.free`)

## v1.0.369 (Build 370) — Task Queue Foundation (Step 1)
- Added **`task_queue_gateway`** (Tool #97, included in Compact Live Set) with actions: `queue_add`, `queue_status`, `queue_pause`, `queue_resume`, `queue_skip`, `queue_cancel`.
- Added internal **`queue_step_router`** (`QueueStepRouter.kt`) mapping strictly to real read-only tools in `DeviceToolsExecutor`: `get_battery`, `get_device_info`, `get_storage_info`, `get_network_info`, `smart_thermal_cooling_guard`.
- Persisted queue state atomically via `kotlinx.serialization` JSON (`filesDir/task_queues.json`) with `WorkManager` (`TaskQueueWorker`) execution — zero Room/KSP/KAPT dependencies added.
- Enforced single-source tier limits (`FREE=2`, `PRO=10`, `MAX=20`, canonical verified `Admin=Unlimited`), continue-on-failure semantics, and risky-step blocking (`BLOCKED_PENDING_CONFIRM`, `"confirm gate not yet enabled"`).
- Exposed read-only `taskQueueSummaryFlow` inside `JarvisHudRepository` for floating HUD mini list consumption.
- Added pure-JVM `TaskQueuePolicyTest` (9 unit tests) covering limits, rejection, continue-on-failure, risky steps, pause/resume, cancel, skip, unknown step, and empty queue.
