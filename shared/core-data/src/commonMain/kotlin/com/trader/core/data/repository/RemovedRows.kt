package com.trader.core.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Rows the active merchant removed on this device. A list that the server sent before it heard of the removal still
 * names them, and must not bring them back.
 */
class RemovedRows<Id> {
    private val mutex = Mutex()
    private val ids = mutableSetOf<Id>()

    /** Another merchant uses the same ids for other rows. [waiting]: removals the server has not confirmed yet. */
    suspend fun startOver(waiting: Collection<Id> = emptyList()) = mutex.withLock { ids.clear(); ids += waiting; Unit }
    suspend fun remove(id: Id, delete: suspend () -> Unit) = mutex.withLock { ids += id; delete() }
    suspend fun receive(id: Id, write: suspend () -> Unit) = mutex.withLock { if (id !in ids) write() }
}
