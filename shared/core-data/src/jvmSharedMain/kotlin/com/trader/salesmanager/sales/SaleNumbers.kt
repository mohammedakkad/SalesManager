package com.trader.salesmanager.sales

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.trader.core.data.local.db.AppDatabase
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.flow.first

/**
 * The number of a new sale, which is also printed on its invoice. The devices of a shop sell without a connection as
 * well, so each needs numbers that no other gives out: every hundred thousand numbers are the range of one device.
 *
 * A shop with one device never notices: it counts on from 1. Only when a new sale of another device appears in the range
 * of this one does this one move to a range of its own.
 */
class SaleNumbers(private val db: AppDatabase, private val store: DataStore<Preferences>) {
    private val ranges = ConcurrentHashMap<String, Long>()

    /** To be called in the transaction that writes the sale. */
    suspend fun next(merchantId: String): Long {
        var range = range(merchantId)
        while (true) {
            val first = range * SIZE + 1
            val number = (highest(first, (range + 1) * SIZE) ?: (first - 1)) + 1
            if (number <= (range + 1) * SIZE) return number
            range = move(merchantId)
        }
    }

    /**
     * New sales of other devices. If one of them counts where this one does, this one leaves before both give out the same
     * number. A device that has not sold anything yet may be the only one, with its application installed again.
     */
    suspend fun received(merchantId: String, numbers: List<Long>) {
        if (numbers.isEmpty() || db.saleOperationDao().highestTransaction(merchantId) == null) return
        if (numbers.any { isOwn(merchantId, it) }) move(merchantId)
    }

    suspend fun isOwn(merchantId: String, number: Long) = rangeOf(number) == range(merchantId)

    /** Another device counts in the same range. */
    suspend fun move(merchantId: String): Long {
        val used = db.transactionDao().usedRanges(SIZE).toSet() + range(merchantId)
        val free = listOf(1L..9L, 10L..99L, 100L..9_999L).firstNotNullOf { range -> range.filter { it !in used }.takeIf { it.isNotEmpty() } }
        return free[Random.nextInt(free.size)].also { keep(merchantId, it) }
    }

    private suspend fun range(merchantId: String): Long = ranges[merchantId] ?: (store.data.first()[key(merchantId)] ?: earlierRange(merchantId)).also { ranges[merchantId] = it }

    /** This device has sold already, or it finds the sales of other devices. */
    private suspend fun earlierRange(merchantId: String): Long {
        val sold = db.saleOperationDao().highestTransaction(merchantId)?.takeIf { it > 0 }
        if (sold != null) return rangeOf(sold)
        val used = db.transactionDao().usedRanges(SIZE).toSet()
        return if (used.all { it == 0L }) 0 else { ranges[merchantId] = 0; move(merchantId) }
    }

    private suspend fun keep(merchantId: String, range: Long) {
        ranges[merchantId] = range
        store.edit { it[key(merchantId)] = range }
    }

    /** Deleted sales keep their number: the server remembers it. */
    private suspend fun highest(from: Long, to: Long): Long? =
        listOfNotNull(db.transactionDao().highestIn(from, to), db.saleOutboxDao().highestAggregate(from, to), db.saleOperationDao().highestIn(from, to)).maxOrNull()

    private fun rangeOf(number: Long) = (number - 1).coerceAtLeast(0) / SIZE
    private fun key(merchantId: String) = longPreferencesKey("sale_numbers|$merchantId")

    companion object { const val SIZE = 100_000L }
}
