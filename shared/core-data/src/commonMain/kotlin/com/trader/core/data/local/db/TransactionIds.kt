package com.trader.core.data.local.db

/**
 * Makes new transaction ids start above [highestId], so a restore never reuses the id of a deleted sale.
 * Call inside a transaction.
 */
expect suspend fun AppDatabase.reserveTransactionIds(highestId: Long)

internal const val INSERT_TRANSACTION_SEQUENCE =
    "INSERT INTO sqlite_sequence(name,seq) SELECT 'transactions',? WHERE NOT EXISTS(SELECT 1 FROM sqlite_sequence WHERE name='transactions')"
internal const val RAISE_TRANSACTION_SEQUENCE =
    "UPDATE sqlite_sequence SET seq=MAX(COALESCE(seq,0),?) WHERE name='transactions'"
