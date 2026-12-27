package com.trader.core.sync

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * This device sends one thing at a time: either a queued sale, or a row that was changed without a sale (a price, counted
 * stock, a corrected box). Both write the same stock and the same boxes, so an older row that arrives after a sale would
 * undo the sale on the server, and the next sale would look like a conflict.
 *
 * Whoever sends a row reads it inside [alone], and only if no sale is queued.
 */
class SendingOrder {
    private val mutex = Mutex()
    suspend fun <T> alone(send: suspend () -> T): T = mutex.withLock { send() }

    private val takenBackEvents = MutableStateFlow(0)
    /** Changes whenever a sale of this device was given up. The rows it had replaced are missing until the server's are read again. */
    val takenBack: StateFlow<Int> = takenBackEvents
    fun tookBack() = takenBackEvents.update { it + 1 }
}
