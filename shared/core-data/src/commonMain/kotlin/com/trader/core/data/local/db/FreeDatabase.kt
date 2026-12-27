package com.trader.core.data.local.db

/** The database of free use, seen from a process that works on the database of an account. */
fun interface FreeDatabase {
    /** Opens it, or returns null if it was never written or is the one already open. The caller closes it. */
    fun open(): AppDatabase?
}
