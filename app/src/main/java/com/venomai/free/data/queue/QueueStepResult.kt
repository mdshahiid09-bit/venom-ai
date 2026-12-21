package com.venomai.free.data.queue

/**
 * Common result contract returned by internal QueueStepRouter.
 * Never exposes raw exception messages to users.
 */
data class QueueStepResult(
    val status: QueueStepStatus,
    val summary: String,
    val data: Map<String, String> = emptyMap(),
    val errorReason: String? = null
)
