package com.trader.core.data.local.db

actual suspend fun AppDatabase.reserveTransactionIds(highestId: Long) {
    openHelper.writableDatabase.execSQL(INSERT_TRANSACTION_SEQUENCE, arrayOf(highestId))
    openHelper.writableDatabase.execSQL(RAISE_TRANSACTION_SEQUENCE, arrayOf(highestId))
}
