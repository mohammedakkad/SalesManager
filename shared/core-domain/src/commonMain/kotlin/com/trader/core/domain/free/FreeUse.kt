package com.trader.core.domain.free

import kotlinx.coroutines.flow.Flow

/**
 * Use without an account: everything stays on this device, in a database of its own, and new sales are limited.
 * It stands in the place of a merchant code, so the local rules are the same as for an account.
 */
object FreeUse {
    /** No account has this code: the server is never asked about it and never told about it. */
    const val MERCHANT = "free-local"

    fun isFree(merchant: String): Boolean = merchant == MERCHANT
}

/** How many new sales free use allows in each running calendar period. The shorter periods come first. */
enum class FreePeriod(val limit: Int) { DAY(10), WEEK(50), MONTH(150) }

/** The new sales written so far in the running day, week and month. A sale that was deleted still counts. */
data class FreeUsage(val day: Int = 0, val week: Int = 0, val month: Int = 0) {
    fun used(period: FreePeriod): Int = when (period) {
        FreePeriod.DAY -> day
        FreePeriod.WEEK -> week
        FreePeriod.MONTH -> month
    }

    fun left(period: FreePeriod): Int = (period.limit - used(period)).coerceAtLeast(0)

    /** The period with the least room: a week can end before the day's share does. */
    val tightest: FreePeriod get() = FreePeriod.entries.minBy(::left)

    /** The period to wait for, or null while a sale can still be written. Of several it is the one that ends last. */
    val reached: FreePeriod? get() = FreePeriod.entries.lastOrNull { left(it) == 0 }
}

/** Counts what free use has taken. */
interface FreeQuota {
    /** The usage now and after every change, also when a new day begins. */
    fun observe(): Flow<FreeUsage>

    /** Throws [FreeLimitReached] when no further sale is allowed. */
    suspend fun requireRoom()
}

class FreeLimitReached(val period: FreePeriod) : Exception("The free limit of the ${period.name.lowercase()} is reached")
