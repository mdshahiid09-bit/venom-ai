package com.venomai.free.data.live

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BusySpeechQueueTest {
    @After
    fun tearDown() {
        BusySpeechQueue.clearForTest()
    }

    @Test
    fun waitsUntilQuietWindowBeforeDispatching() = runTest {
        var busy = true
        val sent = mutableListOf<String>()
        BusySpeechQueue.enqueue(
            prompt = "Battery 15% alert",
            scope = this,
            isBusy = { busy },
            dispatch = { sent.add(it) }
        )
        advanceTimeBy(1_500L)
        assertEquals(0, sent.size)

        busy = false
        advanceTimeBy(1_500L)
        assertEquals(listOf("Battery 15% alert"), sent)
    }
}
