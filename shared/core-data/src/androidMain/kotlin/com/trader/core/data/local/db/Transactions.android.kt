package com.trader.core.data.local.db

import androidx.room.withTransaction

/** Exactly Room's Android transaction, as the repositories used before they became shared code. */
actual suspend fun <R> AppDatabase.inTransaction(block: suspend () -> R): R = withTransaction(block)

actual suspend fun AppDatabase.isInTransaction(): Boolean = inTransaction()
