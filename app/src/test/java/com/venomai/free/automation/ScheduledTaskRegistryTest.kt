package com.venomai.free.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledTaskRegistryTest {

    @Test
    fun upsertTask_reschedulesExistingTargetWithoutDuplicate() {
        val engine = InMemoryTaskRegistryEngine()
        val first = engine.upsertTask("set_torch", "set_torch", """{"on":false}""", "Torch OFF", 5_000L)
        val second = engine.upsertTask("set_torch", "set_torch", """{"on":false}""", "Torch OFF", 12_000L)

        assertFalse(first.wasRescheduled)
        assertTrue(second.wasRescheduled)
        assertEquals(first.record.id, second.record.id)
        assertEquals(1, engine.listPending().size)
        assertEquals(12_000L, engine.listPending().first().triggerAtEpochMs)
    }

    @Test
    fun upsertTask_allowsSimultaneousDistinctTargets() {
        val engine = InMemoryTaskRegistryEngine()
        engine.upsertTask("set_torch", "set_torch", """{"on":false}""", "Torch OFF", 5_000L)
        engine.upsertTask("toggle_wifi", "toggle_wifi", """{"on":false}""", "Wi-Fi OFF", 60_000L)

        val pending = engine.listPending()
        assertEquals(2, pending.size)
        assertEquals("set_torch", pending[0].targetKey)
        assertEquals("toggle_wifi", pending[1].targetKey)
    }

    @Test
    fun cancelByIdOrTarget_cancelsPendingTaskCleanly() {
        val engine = InMemoryTaskRegistryEngine()
        engine.upsertTask("set_torch", "set_torch", """{"on":false}""", "Torch OFF", 10_000L)

        val cancelled = engine.cancelByIdOrTarget("set_torch")
        assertNotNull(cancelled)
        assertEquals(ScheduledTaskStatus.CANCELLED, cancelled?.status)
        assertTrue(engine.listPending().isEmpty())
    }

    @Test
    fun recoverableAfterReboot_returnsOnlyFuturePendingTasks() {
        val engine = InMemoryTaskRegistryEngine()
        engine.upsertTask("past_task", "set_torch", "{}", "Past", 1_000L)
        engine.upsertTask("future_task", "toggle_wifi", "{}", "Future", 50_000L)
        val cancelled = engine.upsertTask("cancelled_task", "set_volume", "{}", "Cancelled", 60_000L)
        engine.cancelByIdOrTarget(cancelled.record.id)

        val recoverable = engine.recoverableAfterReboot(nowEpochMs = 10_000L)
        assertEquals(1, recoverable.size)
        assertEquals("future_task", recoverable.first().targetKey)
    }
}
