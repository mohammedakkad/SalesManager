package com.trader.core.domain.free

/** Takes what was written in free use into the account that replaces it, if that account is still empty. */
interface FreeDataMove {
    /**
     * Call when [code] was accepted and its database is open, before it is signed in. Throws when the server cannot
     * be asked or does not confirm; then nothing may be signed in, and the same call can be made again.
     */
    suspend fun moveInto(code: String): FreeMove

    /** For an application without free use. */
    object None : FreeDataMove {
        override suspend fun moveInto(code: String): FreeMove = FreeMove.Nothing
    }
}

sealed interface FreeMove {
    /** Free use wrote nothing, or its data already found its account. */
    data object Nothing : FreeMove

    /** The account has data of its own, so the data of free use stays apart, on this device. */
    data object Kept : FreeMove

    data class Moved(val sales: Int, val customers: Int, val products: Int) : FreeMove
}
