package com.venomai.free.data.queue

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class QueueStepStatus {
    PENDING,
    RUNNING,
    DONE,
    FAILED,
    SKIPPED,
    CANCELLED,
    BLOCKED_PENDING_CONFIRM
}

@Serializable
enum class QueueStatus {
    IDLE,
    RUNNING,
    PAUSED,
    COMPLETED,
    CANCELLED
}

/**
 * Supported step types mapped strictly to real read-only tools in DeviceToolsExecutor
 * plus blocked risky action categories pending a future confirmation gate.
 */
@Serializable
enum class QueueStepType(val id: String, val isRisky: Boolean = false, val realToolName: String? = null) {
    GET_BATTERY("get_battery", isRisky = false, realToolName = "get_battery"),
    GET_DEVICE_INFO("get_device_info", isRisky = false, realToolName = "get_device_info"),
    GET_STORAGE_INFO("get_storage_info", isRisky = false, realToolName = "get_storage_info"),
    GET_NETWORK_INFO("get_network_info", isRisky = false, realToolName = "get_network_info"),
    SMART_THERMAL_COOLING_GUARD(
        "smart_thermal_cooling_guard",
        isRisky = false,
        realToolName = "smart_thermal_cooling_guard"
    ),
    DELETE("delete", isRisky = true),
    SEND("send", isRisky = true),
    INSTALL("install", isRisky = true),
    MOVE("move", isRisky = true),
    UNKNOWN("unknown", isRisky = false);

    companion object {
        fun fromRaw(raw: String?): QueueStepType {
            val clean = raw?.trim()?.lowercase(Locale.ROOT)?.replace('-', '_') ?: return UNKNOWN
            return entries.firstOrNull { it.id == clean } ?: when {
                clean == "battery" -> GET_BATTERY
                clean == "device" || clean == "device_info" -> GET_DEVICE_INFO
                clean == "storage" || clean == "storage_info" -> GET_STORAGE_INFO
                clean == "network" || clean == "network_info" -> GET_NETWORK_INFO
                clean == "thermal" || clean == "cooling" -> SMART_THERMAL_COOLING_GUARD
                clean == "remove" -> DELETE
                else -> UNKNOWN
            }
        }
    }
}

@Serializable
data class QueueStep(
    val id: String,
    val type: QueueStepType,
    val label: String,
    val status: QueueStepStatus = QueueStepStatus.PENDING,
    val summary: String = "",
    val errorReason: String? = null,
    val rawTypeInput: String = type.id
)

@Serializable
data class TaskQueueRecord(
    val queueId: String = "default_queue",
    val status: QueueStatus = QueueStatus.IDLE,
    val currentIndex: Int = 0,
    val steps: List<QueueStep> = emptyList(),
    val updatedAtMs: Long = 0L
)
