package com.trader.core.domain.repository

/**
 * Keeps each merchant's local data in its own database. Signing in as another merchant takes effect only after
 * the application restarts, because everything already running holds the previous database.
 */
interface MerchantDataGate {
    /** True if the database this process opened is the one of [code]; only then may [code] be signed in. */
    fun isOpenFor(code: String): Boolean

    /** Chooses the database of [code] for the next start. Returns true if a restart is needed first. */
    fun select(code: String): Boolean

    /** Restarts the application; the sign-in of [code] continues from [takePendingCode]. */
    fun restartToContinue(code: String)

    /** The code whose sign-in a restart interrupted, returned once. */
    fun takePendingCode(): String?

    /** For tests and previews: one database for every code. */
    object SingleDatabase : MerchantDataGate {
        override fun isOpenFor(code: String) = true
        override fun select(code: String) = false
        override fun restartToContinue(code: String) = Unit
        override fun takePendingCode(): String? = null
    }
}
