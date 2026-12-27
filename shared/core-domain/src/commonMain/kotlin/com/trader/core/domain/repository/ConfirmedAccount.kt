package com.trader.core.domain.repository

/**
 * Remembers that the server confirmed the signed-in account, so that the next start opens the application at once and
 * asks the server meanwhile. A closed account is therefore still found at every start that has a connection.
 */
interface ConfirmedAccount {
    /** True if the merchant that is signed in now was confirmed recently enough to open without waiting for the server. */
    suspend fun isConfirmed(): Boolean

    /** The server has just said that [code] is active. Ignored if another merchant signed in meanwhile. */
    suspend fun confirm(code: String)

    /** The next start waits for the server again. */
    suspend fun forget()

    /** Nothing is remembered: every start waits for the server. */
    object Never : ConfirmedAccount {
        override suspend fun isConfirmed() = false
        override suspend fun confirm(code: String) = Unit
        override suspend fun forget() = Unit
    }
}
