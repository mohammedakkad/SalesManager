package com.trader.core.data.local.db

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

actual suspend fun <R> AppDatabase.inTransaction(block: suspend () -> R): R =
    useWriterConnection { connection ->
        connection.immediateTransaction { withContext(OpenTransaction(this@inTransaction)) { block() } }
    }

// Android asks the thread. Here the transaction belongs to the coroutine, so its context remembers it.
actual suspend fun AppDatabase.isInTransaction(): Boolean =
    currentCoroutineContext()[OpenTransaction]?.database === this

private class OpenTransaction(val database: AppDatabase) : AbstractCoroutineContextElement(OpenTransaction) {
    companion object Key : CoroutineContext.Key<OpenTransaction>
}
