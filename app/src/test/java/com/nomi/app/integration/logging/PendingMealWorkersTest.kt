package com.nomi.app.integration.logging

import com.nomi.app.data.local.entity.PendingFoodLogEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PendingMealWorkersTest {
    @Test
    fun `new arrivals use free slots and any completion admits the next meal`() = runTest {
        val queue = mutableListOf(entry(1))
        val started = mutableListOf<Long>()
        val gates = (1L..4L).associateWith { CompletableDeferred<Unit>() }
        val workers = PendingMealWorkers(this, 2, { queue.toList() }) { meal ->
            started += meal.id
            gates.getValue(meal.id).await()
            queue.remove(meal)
        }
        val firstDrain = launch { workers.drain() }
        runCurrent()
        queue += listOf(entry(2), entry(3), entry(4))
        val secondDrain = launch { workers.drain() }
        runCurrent()
        assertEquals(listOf(1L, 2L), started)
        assertEquals(2, workers.activeCount.value)
        gates.getValue(2).complete(Unit)
        runCurrent()
        assertEquals(listOf(1L, 2L, 3L), started)
        assertTrue(firstDrain.isActive && secondDrain.isActive)

        queue.remove(entry(3))
        workers.cancel(3)
        runCurrent()
        assertEquals(listOf(1L, 2L, 3L, 4L), started)
        gates.getValue(4).complete(Unit)
        gates.getValue(1).complete(Unit)
        runCurrent()
        assertTrue(firstDrain.isCompleted && secondDrain.isCompleted)
        assertEquals(0, workers.activeCount.value)
        assertTrue(queue.isEmpty())
    }

    @Test
    fun `a completion during a pending snapshot does not replay a stale row`() = runTest {
        val saved = CompletableDeferred<Unit>()
        var scans = 0
        var processed = 0
        val workers = PendingMealWorkers(this, 2, {
            when (++scans) {
                1 -> listOf(entry(1))
                2 -> {
                    saved.complete(Unit)
                    kotlinx.coroutines.yield()
                    listOf(entry(1))
                }
                else -> emptyList()
            }
        }) {
            processed++
            saved.await()
        }
        launch { workers.drain() }
        runCurrent()
        workers.drain()
        assertEquals(1, processed)
    }

    private fun entry(id: Long) = PendingFoodLogEntity(
        id = id, localDate = "2026-12-11", inputText = "meal $id", inputMethod = "TYPE",
        status = PendingLoggingStatus.PROCESSING, createdAtEpochMillis = 0, updatedAtEpochMillis = 0,
    )
}
