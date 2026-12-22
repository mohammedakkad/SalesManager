package com.trader.core.data.local.db

import androidx.room.useWriterConnection

actual suspend fun AppDatabase.reserveTransactionIds(highestId: Long) {
    useWriterConnection { connection ->
        for (sql in listOf(INSERT_TRANSACTION_SEQUENCE, RAISE_TRANSACTION_SEQUENCE)) {
            connection.usePrepared(sql) { statement ->
                statement.bindLong(1, highestId)
                statement.step()
            }
        }
    }
}
