package com.trader.salesmanager.sales

import com.trader.core.data.local.dao.SaleOutboxDao
import com.trader.core.domain.free.FreeLimitReached
import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeQuota
import com.trader.core.domain.free.FreeUsage
import com.trader.core.domain.free.FreeUse
import java.util.Calendar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.transformLatest

/**
 * Counts the journal of sale commands instead of the sales, so deleting a sale gives nothing back. The periods are the
 * calendar's, with the same first day of the week as the reports. Setting the clock back gives nothing either: what
 * was written "later" is still counted.
 */
class FreeQuotaImpl(
    private val journal: SaleOutboxDao,
    private val now: () -> Calendar = Calendar::getInstance,
) : FreeQuota {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<FreeUsage> = journal.observeLatestSequence().distinctUntilChanged()
        .transformLatest { while (true) { emit(Unit); delay(untilTomorrow()) } }
        .mapLatest { usage() }
        .distinctUntilChanged()

    override suspend fun requireRoom() {
        usage().reached?.let { throw FreeLimitReached(it) }
    }

    private suspend fun usage() = FreeUsage(
        day = journal.createdSince(FreeUse.MERCHANT, startOf(FreePeriod.DAY)),
        week = journal.createdSince(FreeUse.MERCHANT, startOf(FreePeriod.WEEK)),
        month = journal.createdSince(FreeUse.MERCHANT, startOf(FreePeriod.MONTH)),
    )

    private fun startOf(period: FreePeriod): Long = midnight().apply {
        when (period) {
            FreePeriod.DAY -> Unit
            FreePeriod.WEEK -> while (get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) add(Calendar.DAY_OF_MONTH, -1)
            FreePeriod.MONTH -> set(Calendar.DAY_OF_MONTH, 1)
        }
    }.timeInMillis

    private fun untilTomorrow(): Long =
        (midnight().apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis - now().timeInMillis).coerceAtLeast(1_000)

    private fun midnight() = now().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
}
