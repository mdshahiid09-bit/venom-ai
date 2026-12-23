package com.venomai.free.data.live

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class BusySpeechQueueTest {
    @After
    fun tearDown() {
        BusySpeechQueue.clearForTest()
    }

    @Test
    fun waitsUntilQuietWindowBeforeDispatching() = runBlocking {
        var busy = true
        val sent = mutableListOf<String>()
        BusySpeechQueue.enqueue(
            prompt = "Battery 15% alert",
            scope = this,
            isBusy = { busy },
            dispatch = { sent.add(it) }
        )
        delay(600L)
        assertEquals(0, sent.size)

        busy = false
        delay(1_400L)
        assertEquals(listOf("Battery 15% alert"), sent)
    }
}
