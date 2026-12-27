package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.FreeDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.domain.free.FreeDataMove
import com.trader.core.domain.free.FreeMove
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.SyncStatus
import com.trader.salesmanager.ui.settings.backup.BackupLedger
import com.trader.salesmanager.ui.settings.backup.BackupPayload
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

/**
 * The server gets the data first and this device after it, so that nothing here waits to be sent and no listener can
 * take a row for one that was deleted elsewhere. The products go up on their own; the sales, the customers and the
 * money follow in one write, which is the one that counts. The database of free use is only read.
 */
class FreeDataMoveImpl(
    private val account: AppDatabase,
    private val free: FreeDatabase?,
    private val sync: FirebaseSyncService,
    private val products: ProductFirestoreService,
    private val store: DataStore<Preferences>,
) : FreeDataMove {

    override suspend fun moveInto(code: String): FreeMove {
        val before = store.data.first()
        if (before[MOVED_TO] != null || before[FREE_USE_ENDED] == true) return FreeMove.Nothing
        val data = readFree()?.takeIf { it.hasWork() } ?: return FreeMove.Nothing
        val payload = data.ownedBy(code)
        // A move that was interrupted finds its own rows, here or on the server.
        val resumed = before[MOVING_TO] == code
        if (!accountIsEmptyHere(code)) {
            if (!resumed) return FreeMove.Kept
        } else {
            val free = withTimeout(ASK_MILLIS) {
                if (resumed) sync.holdsOnly(code, payload) else sync.isEmptyAccount(code) && products.isEmptyCatalog(code)
            }
            if (!free) return FreeMove.Kept
            store.edit { it[MOVING_TO] = code }
            withTimeout(SEND_MILLIS) {
                products.uploadCatalog(code, payload)
                sync.uploadLedger(code, payload)
            }
            BackupLedger(account, code).restore(payload)
        }
        store.edit {
            it[MOVED_TO] = code
            it[JUST_MOVED] = true
            it.remove(MOVING_TO)
        }
        return FreeMove.Moved(payload.transactions.size, payload.customers.count { it.id != VISITOR }, payload.products.size)
    }

    private suspend fun readFree(): BackupPayload? {
        val database = free?.open() ?: return null
        return try { BackupLedger(database, FreeUse.MERCHANT).collect() } finally { database.close() }
    }

    private suspend fun accountIsEmptyHere(code: String): Boolean =
        !account.saleOutboxDao().hasHistoryFor(code) && account.transactionDao().getAllOnce().isEmpty() &&
            account.customerDao().getAllOnce().none { it.id != VISITOR } && account.productDao().getAllWithUnitsOnce().isEmpty()

    private fun BackupPayload.hasWork() = transactions.isNotEmpty() || products.isNotEmpty() || customers.any { it.id != VISITOR }

    companion object {
        private const val VISITOR = -1L
        private const val ASK_MILLIS = 20_000L
        private const val SEND_MILLIS = 120_000L

        private val MOVING_TO = stringPreferencesKey("free_moving_to")
        private val MOVED_TO = stringPreferencesKey("free_moved_to")

        /** The account's data is already here, so signing in need not download it. */
        internal val JUST_MOVED = booleanPreferencesKey("free_just_moved")

        /** An account followed free use, and took its data or did not. A later account has nothing to do with it. */
        internal val FREE_USE_ENDED = booleanPreferencesKey("free_use_ended")
    }
}

/** The same rows as the property of [code], and as rows the server has. The journal of free use stays behind. */
internal fun BackupPayload.ownedBy(code: String): BackupPayload {
    val synced = SyncStatus.SYNCED.name
    return copy(
        customers = customers.map { it.copy(syncStatus = synced) },
        transactions = transactions.map { it.copy(syncStatus = synced) },
        products = products.map { it.copy(merchantId = code, syncStatus = synced) },
        productUnits = productUnits.map { it.copy(syncStatus = synced) },
        stockMovements = stockMovements.map { it.copy(merchantId = code, syncStatus = synced) },
        invoiceItems = invoiceItems.map { it.copy(merchantId = code, syncStatus = synced) },
        inventorySessions = inventorySessions.map { it.copy(merchantId = code) },
        returnInvoices = returnInvoices.map { it.copy(merchantId = code, syncStatus = synced) },
        employees = employees.map {
            // The id of the first manager names the account.
            it.copy(id = if (it.id == "admin_${FreeUse.MERCHANT}") "admin_$code" else it.id, merchantId = code, syncStatus = synced)
        },
        cashBoxes = cashBoxes.map { it.copy(merchantId = code, syncStatus = synced) },
        cashBoxMovements = cashBoxMovements.map { it.copy(merchantId = code, syncStatus = synced) },
        saleOperations = emptyList(),
        saleOutbox = emptyList(),
    )
}
