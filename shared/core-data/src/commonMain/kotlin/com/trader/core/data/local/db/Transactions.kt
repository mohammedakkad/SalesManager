package com.trader.core.data.local.db

/** Runs [block] in one write transaction; an exception rolls everything back. */
expect suspend fun <R> AppDatabase.inTransaction(block: suspend () -> R): R

/** Whether the caller runs inside [inTransaction] of this database, so that uploads wait for the commit. */
expect suspend fun AppDatabase.isInTransaction(): Boolean
