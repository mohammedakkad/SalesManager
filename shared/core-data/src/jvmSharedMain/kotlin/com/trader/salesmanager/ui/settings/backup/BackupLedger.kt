package com.trader.salesmanager.ui.settings.backup

import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import com.trader.salesmanager.sales.outbox.Corrections
import com.trader.salesmanager.sales.outbox.ConditionalProtocol
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.reserveTransactionIds
import com.trader.core.data.local.entity.CustomerEntity

/** What a backup reads from and writes to the database, shared by Android and desktop. */
class BackupLedger(
    private val database: AppDatabase,
    private val merchantId: String,
    private val currentMerchant: (suspend () -> String)? = null,
) {
    /** Everything the active merchant exports, read in one transaction. */
    suspend fun collect(): BackupPayload = database.inTransaction {
        val merchantId = currentMerchant?.invoke() ?: this@BackupLedger.merchantId
        if (currentMerchant != null) require(merchantId.isNotBlank()) { "Merchant session ended" }
        val productRelations = database.productDao().getAllWithUnitsOnce()
        BackupPayload(
            schemaVersion = BACKUP_FORMAT_VERSION,
            exportedAt = System.currentTimeMillis(),
            customers = database.customerDao().getAllOnce(),
            transactions = database.transactionDao().getAllOnce(),
            paymentMethods = database.paymentMethodDao().getAllOnce(),
            products = productRelations.map { it.product },
            productUnits = productRelations.flatMap { it.units },
            stockMovements = database.stockMovementDao().getAllOnce(),
            invoiceItems = database.invoiceItemDao().getAllOnce(),
            inventorySessions = database.inventoryDao().getAllSessionsOnce(),
            inventorySessionItems = database.inventoryDao().getAllSessionItemsOnce(),
            returnInvoices = database.returnDao().getAllInvoicesOnce(),
            returnItems = database.returnDao().getAllItemsOnce(),
            employees = database.employeeDao().getAllOnce(merchantId),
            cashBoxes = database.cashBoxDao().getAllOnce(),
            cashBoxMovements = database.cashBoxMovementDao().getAllOnce(),
            saleOperations = database.saleOperationDao().allForMerchant(merchantId),
            saleOutbox = database.saleOutboxDao().all().filter { it.merchantId == merchantId }
        )
    }

    fun validate(payload: BackupPayload) {
        val hasData = payload.customers.orEmpty().isNotEmpty() ||
            payload.transactions.orEmpty().isNotEmpty() ||
            payload.products.orEmpty().isNotEmpty() ||
            payload.paymentMethods.orEmpty().isNotEmpty()
        if (!hasData) {
            throw BackupException.EmptyBackup
        }
        // One infinite amount or total would make the figures of the shop unreadable, and nobody could take it out again.
        if (!payload.amounts().all { it == null || kotlin.math.abs(it) < 1e100 }) throw BackupException.Corrupted
        // The next id is one more than the highest: after the last possible number nothing could be sold any more.
        if (!payload.ids().all { it in -HIGHEST_ID..HIGHEST_ID }) throw BackupException.Corrupted
    }

    private fun BackupPayload.ids(): Sequence<Long> = customers.orEmpty().asSequence().map { it.id } +
        paymentMethods.orEmpty().asSequence().map { it.id } + transactions.orEmpty().asSequence().map { it.id } +
        saleOperations.orEmpty().asSequence().map { it.transactionId } + saleOutbox.orEmpty().asSequence().map { it.aggregateId }

    private fun BackupPayload.amounts(): Sequence<Double?> = sequence {
        transactions.orEmpty().forEach { yield(it.amount); yield(it.originalAmount) }
        productUnits.orEmpty().forEach { yield(it.price); yield(it.costPrice); yield(it.quantityInStock); yield(it.lowStockThreshold) }
        stockMovements.orEmpty().forEach { yield(it.quantity); yield(it.quantityBefore); yield(it.quantityAfter) }
        invoiceItems.orEmpty().forEach { yield(it.quantity); yield(it.pricePerUnit); yield(it.totalPrice) }
        inventorySessionItems.orEmpty().forEach { yield(it.systemQuantity); yield(it.actualQuantity) }
        returnInvoices.orEmpty().forEach { yield(it.totalRefund) }
        returnItems.orEmpty().forEach {
            yield(it.originalQuantity); yield(it.returnedQuantity); yield(it.pricePerUnit); yield(it.costPricePerUnit); yield(it.totalRefund); yield(it.lostProfit)
        }
        cashBoxes.orEmpty().forEach { yield(it.currentBalance); yield(it.initialBalance) }
        cashBoxMovements.orEmpty().forEach { yield(it.amountDelta); yield(it.balanceAfter) }
    }

    /** Replaces the local data with [payload] in one transaction; any failure leaves the database unchanged. */
    suspend fun restore(payload: BackupPayload) {
        validate(payload)
        val merchantId = currentMerchant?.invoke() ?: this@BackupLedger.merchantId
        if (currentMerchant != null) require(merchantId.isNotBlank()) { "Merchant session ended" }
        database.inTransaction {
            val knownEvents = database.saleOutboxDao().all().associateBy { it.eventId }
            // A counted stock or box is no sale: like the rows themselves, it may be older or missing in the backup.
            val knownSales = knownEvents.filterValues { it.eventType != ConditionalProtocol.CORRECTION }
            val restoredEvents = payload.saleOutbox.orEmpty().associateBy { it.eventId }
            fun identity(event: com.trader.core.data.local.entity.SaleOutboxEntity) = event.copy(state="PENDING",retryCount=0,nextAttemptAt=0,
                leaseOwner=null,leaseExpiresAt=null,updatedAt=0,acknowledgedAt=null,remoteReceipt=null,lastError=null)
            // The same event before or after an update of the application, or before its sale got another number.
            fun sameInAnotherForm(left: com.trader.core.data.local.entity.SaleOutboxEntity, right: com.trader.core.data.local.entity.SaleOutboxEntity) =
                (left.payloadVersion != right.payloadVersion || left.aggregateId != right.aggregateId) &&
                    identity(left.copy(payloadVersion=right.payloadVersion,aggregateId=right.aggregateId,payload=right.payload)) == identity(right)
            require(knownSales.all { (id,event) -> restoredEvents[id]?.let { identity(it)==identity(event) || sameInAnotherForm(it,event) } == true }) {
                "Backup would discard or rewrite known sale synchronization history; reconcile before restoring"
            }
            val latest = payload.saleOutbox.orEmpty().groupBy { it.merchantId to it.aggregateId }.mapValues { (_,events) -> events.maxOf { it.aggregateRevision } }
            val customerDao = database.customerDao()
            val transactionDao = database.transactionDao()
            val paymentMethodDao = database.paymentMethodDao()
            val productDao = database.productDao()
            val stockMovementDao = database.stockMovementDao()
            val invoiceItemDao = database.invoiceItemDao()
            val inventoryDao = database.inventoryDao()
            val returnDao = database.returnDao()
            val employeeDao = database.employeeDao()
            val cashBoxDao = database.cashBoxDao()
            val cashBoxMovementDao = database.cashBoxMovementDao()

            database.saleOutboxDao().deleteAll()
            database.saleOperationDao().deleteAll()
            cashBoxMovementDao.deleteAll()
            cashBoxDao.deleteAll()
            returnDao.deleteAllInvoices()
            invoiceItemDao.deleteAll()
            stockMovementDao.deleteAll()
            inventoryDao.deleteAllSessionItems()
            inventoryDao.deleteAllSessions()
            productDao.deleteAllProducts()
            transactionDao.deleteAll()
            customerDao.deleteAll()
            employeeDao.deleteAllByMerchant(merchantId)
            paymentMethodDao.deleteAll()

            if (payload.customers.orEmpty().isNotEmpty()) {
                customerDao.insertAll(payload.customers)
            } else {
                customerDao.insertAll(
                    listOf(
                        CustomerEntity(
                            id = -1,
                            name = "زبون زائر",
                            phone = "",
                            createdAt = 0,
                            syncStatus = "SYNCED"
                        )
                    )
                )
            }
            payload.paymentMethods.orEmpty().takeIf { it.isNotEmpty() }?.let {
                paymentMethodDao.insertAll(it)
            }
            payload.products.orEmpty().takeIf { it.isNotEmpty() }?.let {
                productDao.insertProducts(it)
            }
            payload.productUnits.orEmpty().takeIf { it.isNotEmpty() }?.let {
                productDao.insertUnits(it)
            }
            payload.transactions.orEmpty().takeIf { it.isNotEmpty() }?.let {
                transactionDao.insertAll(it)
            }
            payload.invoiceItems.orEmpty().takeIf { it.isNotEmpty() }?.let {
                invoiceItemDao.insertAll(it)
            }
            payload.stockMovements.orEmpty().takeIf { it.isNotEmpty() }?.let {
                stockMovementDao.insertAll(it)
            }
            payload.inventorySessions.orEmpty().takeIf { it.isNotEmpty() }?.let {
                inventoryDao.insertAllSessions(it)
            }
            payload.inventorySessionItems.orEmpty().takeIf { it.isNotEmpty() }?.let {
                inventoryDao.insertSessionItems(it)
            }
            payload.returnInvoices.orEmpty().takeIf { it.isNotEmpty() }?.let {
                returnDao.insertAllInvoices(it)
            }
            payload.returnItems.orEmpty().takeIf { it.isNotEmpty() }?.let {
                returnDao.insertReturnItems(it)
            }
            payload.employees.orEmpty().takeIf { it.isNotEmpty() }?.let {
                employeeDao.insertAll(it)
            }
            payload.cashBoxes.orEmpty().takeIf { it.isNotEmpty() }?.let {
                cashBoxDao.upsertAll(it)
            }
            payload.cashBoxMovements.orEmpty().takeIf { it.isNotEmpty() }?.let {
                cashBoxMovementDao.insertAll(it)
            }

            require(payload.saleOperations.orEmpty().all { it.merchantId == merchantId }) { "Backup command receipts belong to another merchant" }
            payload.saleOperations.orEmpty().forEach { database.saleOperationDao().insert(it) }
            require(payload.saleOutbox.orEmpty().all { it.merchantId == merchantId }) { "Outbox belongs to another merchant" }
            payload.saleOutbox.orEmpty().forEach { event ->
                val known = knownEvents[event.eventId]
                val conflict = event.state=="CONFLICTING" || known?.state=="CONFLICTING"
                // What it did to the stock and the money was taken back before the backup was made. It must not be tried again.
                val gaveWay = event.state=="ACKNOWLEDGED" && event.remoteReceipt==OutboxDispatcher.SUPERSEDED
                val historicalAck = gaveWay || event.aggregateRevision != latest[event.merchantId to event.aggregateId] &&
                    (event.state=="ACKNOWLEDGED" || known?.state=="ACKNOWLEDGED")
                val state = when { conflict -> "CONFLICTING"; historicalAck -> "ACKNOWLEDGED"; else -> "PENDING" }
                database.saleOutboxDao().insert(event.copy(leaseOwner=null,leaseExpiresAt=null,state=state,
                    retryCount=maxOf(event.retryCount,known?.retryCount ?: 0),nextAttemptAt=0,
                    acknowledgedAt=if(historicalAck) event.acknowledgedAt ?: known?.acknowledgedAt else null,
                    remoteReceipt=if(historicalAck) event.remoteReceipt ?: known?.remoteReceipt else null,
                    lastError=if(conflict) known?.lastError ?: event.lastError else if(historicalAck) null else "RESTORE_REVALIDATION_REQUIRED"))
            }
            // Deleted sales still own their IDs through receipts/tombstones, including on a fresh device.
            val highestId = maxOf(payload.transactions.orEmpty().maxOfOrNull { it.id } ?: 0,
                payload.saleOperations.orEmpty().maxOfOrNull { it.transactionId } ?: 0,
                payload.saleOutbox.orEmpty().maxOfOrNull { it.aggregateId } ?: 0)
            if (highestId > 0) database.reserveTransactionIds(highestId)
            transactionDao.recalculateHasItems()
        }
        Corrections.restored()
    }

    private companion object { const val HIGHEST_ID = 1L shl 53 }
}
