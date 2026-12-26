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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.transformLatest

/**
 * Counts the journal of sale commands instead of the sales, so deleting a sale gives nothing back, and adds what was
 * sold [earlier], before the application's data was cleared. The periods are the calendar's. Setting the clock back
 * gives nothing either: what was written "later" is still counted.
 */
class FreeQuotaImpl(
    private val journal: SaleOutboxDao,
    private val earlier: Flow<Map<String, Int>> = flowOf(emptyMap()),
    private val now: () -> Calendar = Calendar::getInstance,
) : FreeQuota {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<FreeUsage> = combine(journal.observeLatestSequence().distinctUntilChanged(), earlier) { _, days -> days }
        .transformLatest { while (true) { emit(it); delay(untilTomorrow()) } }
        .mapLatest(::usage)
        .distinctUntilChanged()

    override suspend fun requireRoom() {
        usage(earlier.first()).reached?.let { throw FreeLimitReached(it) }
    }

    private suspend fun usage(earlier: Map<String, Int>): FreeUsage {
        val time = now()
        val before = earlier.usageAt(time)
        suspend fun since(period: FreePeriod) =
            before.used(period) + journal.createdSince(FreeUse.MERCHANT, time.startOf(period).timeInMillis)
        return FreeUsage(day = since(FreePeriod.DAY), week = since(FreePeriod.WEEK), month = since(FreePeriod.MONTH))
    }

    private fun untilTomorrow(): Long = now().let { time ->
        (time.midnight().apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis - time.timeInMillis).coerceAtLeast(1_000)
    }
}
