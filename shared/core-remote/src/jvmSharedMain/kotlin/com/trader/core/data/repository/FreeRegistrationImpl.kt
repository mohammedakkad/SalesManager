package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.dao.SaleOutboxDao
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import com.trader.core.data.remote.FreeUserService
import com.trader.core.domain.free.DeviceIdentity
import com.trader.core.domain.free.FreeRegistration
import com.trader.core.domain.free.FreeUse
import com.trader.salesmanager.sales.EarlierFreeUse
import com.trader.salesmanager.sales.dayKey
import com.trader.salesmanager.sales.midnight
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks the server once what it remembers of this device, and tells it after every sale how many there were that day.
 * The limits themselves are kept here: they hold without a connection, and also while the register is closed.
 */
class FreeRegistrationImpl(
    private val store: DataStore<Preferences>,
    private val journal: SaleOutboxDao,
    private val users: FreeUserService,
    private val device: suspend () -> DeviceIdentity,
    private val earlier: EarlierFreeUse = EarlierFreeUse(store),
    private val now: () -> Calendar = Calendar::getInstance,
) : FreeRegistration {

    override suspend fun register(): Boolean {
        if (earlier.isKnown()) return true
        return try {
            withTimeoutOrNull(ANSWER_MILLIS) { ask(); true } ?: false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: FreeUserService.Refused) {
            true
        } catch (_: Exception) {
            false
        }
    }

    /** The journal may still be here although the answer was forgotten; its sales are not counted twice. */
    private suspend fun ask() {
        val known = users.find(device().key)
        val here = days(since = 0)
        store.edit { if (known == null) it[IS_NEW] = true else it.remove(IS_NEW) }
        earlier.remember(known?.days.orEmpty().mapValues { (day, count) -> count - (here[day] ?: 0) }.filterValues { it > 0 })
    }

    override suspend fun run() {
        store.data.map { it[stringPreferencesKey(MERCHANT_CODE_PREFERENCE)].orEmpty() }.distinctUntilChanged().collectLatest { code ->
            when {
                FreeUse.isFree(code) -> reportFreeUse()
                code.isNotBlank() && store.data.first()[IN_USE] == true -> persistently {
                    users.reportActivated(device().key)
                    store.edit { it.remove(IN_USE) }
                }
            }
        }
    }

    private suspend fun reportFreeUse() {
        persistently { if (!earlier.isKnown()) ask() }
        store.edit { it[IN_USE] = true }
        combine(journal.observeLatestSequence(), earlier.days, store.data.map { it[STORE_NAME_PREFERENCE].orEmpty() }.distinctUntilChanged()) { _, before, shop -> before to shop }
            .collectLatest { (before, shop) ->
                persistently {
                    val recent = now().midnight().apply { add(Calendar.DAY_OF_MONTH, -REPORTED_DAYS) }
                    val here = days(recent.timeInMillis)
                    users.report(device(), shop, here.mapValues { (day, count) -> count + (before[day] ?: 0) }, isNew = store.data.first()[IS_NEW] == true)
                    store.edit { it.remove(IS_NEW) }
                }
            }
    }

    private suspend fun days(since: Long): Map<String, Int> = journal.creationTimes(FreeUse.MERCHANT, since)
        .groupingBy { time -> now().apply { timeInMillis = time }.dayKey() }.eachCount()

    /** Tries again later whatever went wrong: a register that is closed today may be open tomorrow. */
    private suspend fun persistently(block: suspend () -> Unit) {
        while (true) {
            try { return block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { delay(RETRY_MILLIS) }
        }
    }

    private companion object {
        const val ANSWER_MILLIS = 12_000L
        const val RETRY_MILLIS = 15 * 60_000L

        /** More than a month, so that the server has every day that a limit still counts. */
        const val REPORTED_DAYS = 35

        /** The device was unknown to the register, and its first report was not confirmed yet. */
        val IS_NEW = booleanPreferencesKey("free_use_new")

        /** Free use ran here, and the register was not told yet that it ended. */
        val IN_USE = booleanPreferencesKey("free_use_reported")
    }
}
