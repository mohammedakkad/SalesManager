package com.trader.core.sync

import kotlinx.coroutines.flow.flowOf
import com.trader.salesmanager.sales.outbox.ConditionalProtocol
import com.trader.core.data.local.entity.SaleOutboxEntity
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
        outboxDao?.observeUnacknowledged() ?: flowOf(emptyList()),
        outboxDao?.observeSuperseded() ?: flowOf(emptyList())) { legacy, events, superseded ->
        superseded.map { event -> UnsyncedItem("superseded:${event.eventId}", event.itemType(), event.title(), SyncStatus.CONFLICT, event.whatHappened()) } +
            legacy + events.map { event -> UnsyncedItem("outbox:${event.eventId}", event.itemType(), "مزامنة ${event.title()}", when(event.state) {
                "CONFLICTING" -> SyncStatus.CONFLICT
                "FAILED" -> SyncStatus.FAILED
                else -> SyncStatus.PENDING
            }) }
    }

    private fun SaleOutboxEntity.isCorrection() = eventType == ConditionalProtocol.CORRECTION
    private fun SaleOutboxEntity.itemType() = if (isCorrection()) UnsyncedItemType.STOCK_MOVEMENT else UnsyncedItemType.TRANSACTION
    private fun SaleOutboxEntity.title() = if (isCorrection()) "تصحيح يدوي" else "عملية #$aggregateId"

    /** Which change of this device did not count, with its amount, because another device came first. */
    private fun SaleOutboxEntity.whatHappened(): String {
        val other = if (lastError.orEmpty().endsWith("DELETED")) "حذف جهاز آخر هذه العملية قبلك" else "غيّر جهاز آخر هذه العملية قبلك"
        val payload = runCatching { ConditionalProtocol.parse(payload) }.getOrNull()
        fun amount(value: Double?) = value?.let { " (${AppNumberFormat.number(it, "%.2f")})" }.orEmpty()
        return when (eventType) {
            "RETURN" -> "لم يُسجَّل المرتجع${amount(payload?.changes?.firstOrNull { it.path.startsWith("return_invoices/") }?.after?.get("totalRefund")?.let { it as? Number }?.toDouble())}: $other"
            "DELETE" -> "لم تُحذف العملية: $other"
            ConditionalProtocol.CORRECTION -> "لم يُحفظ الرصيد الافتتاحي${amount(payload?.local?.boxes?.firstOrNull()?.initialBalance)}: سجّله جهاز آخر قبلك"
            else -> "لم يُحفظ تعديلك${amount(payload?.local?.transaction?.amount)}: $other"
        }
    }

    override suspend fun markReviewed() { outboxDao?.forgetSuperseded() }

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
