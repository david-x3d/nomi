package com.nomi.app.integration.logging

import com.nomi.app.data.local.entity.PendingFoodLogEntity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One scheduler for the service, job and in-app drains. Each caller waits for idle, but
 * signals arrivals before taking the lock so free slots can be filled during a slow lookup.
 */
internal class PendingMealWorkers(
    private val scope: CoroutineScope,
    private val capacity: Int,
    private val pending: suspend () -> List<PendingFoodLogEntity>,
    private val process: suspend (PendingFoodLogEntity) -> Unit,
) {
    private val scheduler = Mutex()
    private val arrivals = Channel<Unit>(Channel.CONFLATED)
    private val running = ConcurrentHashMap<Long, Job>()
    private val count = MutableStateFlow(0)
    val activeCount = count.asStateFlow()

    fun cancel(id: Long) {
        running[id]?.cancel()
    }

    suspend fun drain() {
        arrivals.trySend(Unit)
        scheduler.withLock {
            while (true) {
                arrivals.tryReceive() // This scan includes all earlier submissions.
                // Only this loop removes jobs, before reading Room. A completion during a
                // read cannot make a stale PROCESSING row eligible for a second launch.
                running.entries.removeIf { it.value.isCompleted }
                if (running.size < capacity) {
                    for (entry in pending()) {
                        if (running.containsKey(entry.id)) continue
                        val job = scope.launch(start = CoroutineStart.LAZY) { process(entry) }
                        running[entry.id] = job
                        job.start()
                        if (running.size == capacity) break
                    }
                }
                count.value = running.size
                if (running.isEmpty()) return
                select<Unit> {
                    arrivals.onReceive { }
                    running.values.forEach { job -> job.onJoin { } }
                }
            }
        }
    }
}
