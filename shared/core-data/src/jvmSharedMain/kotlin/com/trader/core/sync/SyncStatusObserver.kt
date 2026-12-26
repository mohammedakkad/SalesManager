package com.trader.core.sync

import com.trader.core.util.format.AppNumberFormat
import com.trader.core.data.local.dao.CashBoxDao
import com.trader.core.data.local.dao.CashBoxMovementDao
import com.trader.core.data.local.dao.InvoiceItemDao
import com.trader.core.data.local.dao.StockMovementDao
import com.trader.core.data.local.dao.TransactionDao
import com.trader.core.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SyncStatusObserver(
    private val transactionDao: TransactionDao,
    private val cashBoxDao: CashBoxDao,
    private val cashBoxMovementDao: CashBoxMovementDao,
    private val stockMovementDao: StockMovementDao,
    private val invoiceItemDao: InvoiceItemDao,
    private val outboxDao: com.trader.core.data.local.dao.SaleOutboxDao? = null
) : SyncStatusSource {

    private val legacyUnsyncedItems: Flow<List<UnsyncedItem>> = combine(
        transactionDao.observeUnsynced(),
        cashBoxDao.observeUnsynced(),
        cashBoxMovementDao.observeUnsynced(),
        stockMovementDao.observeUnsynced()
    ) { transactions, cashBoxes, cashBoxMovements, stockMovements ->
        val items = mutableListOf<UnsyncedItem>()

        transactions.forEach { entity ->
            val status = runCatching { SyncStatus.valueOf(entity.syncStatus) }
                .getOrDefault(SyncStatus.PENDING)
            val dateStr = AppNumberFormat.formatDate("dd/MM HH:mm", Date(entity.date))
            items.add(
                UnsyncedItem(
                    id = entity.id.toString(),
                    type = UnsyncedItemType.TRANSACTION,
                    label = "${AppNumberFormat.number(entity.amount, "%.0f")} — $dateStr",
                    syncStatus = status
                )
            )
        }

        cashBoxes.forEach { entity ->
            val status = runCatching { SyncStatus.valueOf(entity.syncStatus) }
                .getOrDefault(SyncStatus.PENDING)
            items.add(
                UnsyncedItem(
                    id = entity.id,
                    type = UnsyncedItemType.CASH_BOX,
                    label = entity.paymentMethodName,
                    syncStatus = status
                )
            )
        }

        cashBoxMovements.forEach { entity ->
            val status = runCatching { SyncStatus.valueOf(entity.syncStatus) }
                .getOrDefault(SyncStatus.PENDING)
            items.add(
                UnsyncedItem(
                    id = entity.id,
                    type = UnsyncedItemType.CASH_BOX,
                    label = entity.paymentMethodName,
                    syncStatus = status
                )
            )
        }

        stockMovements.forEach { entity ->
            val status = runCatching { SyncStatus.valueOf(entity.syncStatus) }
                .getOrDefault(SyncStatus.PENDING)
            val qty = if (entity.quantity == entity.quantity.toLong().toDouble())
                entity.quantity.toLong().toString()
            else AppNumberFormat.number(entity.quantity, "%.1f")
            items.add(
                UnsyncedItem(
                    id = entity.id,
                    type = UnsyncedItemType.STOCK_MOVEMENT,
                    label = "${entity.productName} ($qty ${entity.unitLabel})",
                    syncStatus = status
                )
            )
        }

        items.sortedWith(compareByDescending { it.syncStatus == SyncStatus.FAILED })
    }

    private val allUnsyncedItems: Flow<List<UnsyncedItem>> = combine(legacyUnsyncedItems,
        outboxDao?.observeUnacknowledged() ?: kotlinx.coroutines.flow.flowOf(emptyList())) { legacy, events ->
        legacy + events.map { event -> UnsyncedItem("outbox:${event.eventId}", UnsyncedItemType.TRANSACTION,
            "مزامنة عملية #${event.aggregateId}", when(event.state) {
                "CONFLICTING" -> SyncStatus.CONFLICT
                "FAILED" -> SyncStatus.FAILED
                else -> SyncStatus.PENDING
            }) }
    }

    override val globalSyncState: Flow<GlobalSyncState> = combine(
        allUnsyncedItems,
        invoiceItemDao.observeUnsyncedCount()
    ) { items, invoiceItemUnsyncedCount ->
        val totalCount = items.size + invoiceItemUnsyncedCount
        when {
            totalCount == 0 -> GlobalSyncState.AllSynced
            items.any { it.syncStatus == SyncStatus.FAILED || it.syncStatus == SyncStatus.CONFLICT } ->
                GlobalSyncState.Failed(totalCount)
            else -> GlobalSyncState.Pending(totalCount)
        }
    }

    override val unsyncedItems: Flow<List<UnsyncedItem>> = allUnsyncedItems
}
