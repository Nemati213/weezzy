package ru.itmo.nemat.weezzy.feed

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.itmo.nemat.weezzy.network.isTemporary

class FeedImpressions(
    private val scope: CoroutineScope,
    private val visibleMillis: Long,
    private val record: suspend (sessionId: String, entryIds: List<String>) -> Result<Unit>,
) {
    private data class Impression(val sessionId: String, val entryId: String)

    private val counted = mutableSetOf<String>()
    private val pending = mutableListOf<Impression>()
    private val sending = Mutex()
    private var watchedEntryId: String? = null
    private var timer: Job? = null

    fun watch(sessionId: String?, entryId: String?) {
        if (entryId == watchedEntryId) return
        timer?.cancel()
        watchedEntryId = entryId
        if (sessionId == null || entryId == null || entryId in counted) return
        timer = scope.launch {
            delay(visibleMillis)
            counted += entryId
            pending += Impression(sessionId, entryId)
            if (pending.size >= SEND_THRESHOLD) send()
        }
    }

    fun send() {
        if (pending.isNotEmpty()) scope.launch { flush() }
    }

    suspend fun flush() = sending.withLock {
        while (pending.isNotEmpty()) {
            val sessionId = pending.first().sessionId
            val batch = pending.filter { it.sessionId == sessionId }.take(MAX_BATCH)
            val error = record(sessionId, batch.map { it.entryId }).exceptionOrNull()
            when {
                error == null -> pending.removeAll(batch)
                error.isTemporary() -> return@withLock
                else -> pending.removeAll { it.sessionId == sessionId }
            }
        }
    }

    companion object {
        const val SEND_THRESHOLD = 10
        const val MAX_BATCH = 50
    }
}
