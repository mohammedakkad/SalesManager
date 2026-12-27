package com.trader.core.data.repository

import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.entity.*
import com.trader.core.data.remote.recoverSellerRealtime
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.domain.model.*
import com.trader.core.domain.repository.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch

class ReturnRepositoryImpl(
    private val db: AppDatabase,
    private val stockRepo: StockRepository,
    private val transactionRepo: TransactionRepository,
    private val invoiceItemRepo: InvoiceItemRepository,
    private val merchantId: String,
    private val activationRepo: ActivationRepository, // ✅ Added for Realtime Sync
    private val sync: FirebaseSyncService,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val outboxJournal: (suspend (ReturnInvoice, List<ReturnItem>, suspend () -> ReturnInvoice) -> ReturnInvoice)? = null,
    private val takenBack: Flow<*> = emptyFlow<Unit>()
) : ReturnRepository {

    private val dao = db.returnDao()
    private val uploadMutex = Mutex()

    init {
        startRealtimeSync()
    }

    // ✅ دالة التزامن اللحظي المضافة لتطبيق الـ SSOT
    private fun startRealtimeSync() {
        syncScope.launch {
            activationRepo.observeMerchantCode()
                .distinctUntilChanged()
                .collectLatest { code ->
                    if (code.isBlank() || (outboxJournal == null && code != merchantId)) return@collectLatest
                    if (outboxJournal != null) return@collectLatest sync.observeReturnInvoices(code).recoverSellerRealtime()
                        .receiveEach(db.saleOutboxDao().observeOutstanding(), takenBack) { receive(code, it) }
                    sync.observeReturnInvoices(code).recoverSellerRealtime().collect { remoteReturns ->
                        val remoteIds = remoteReturns.map { it.first.id }.toSet()

                        // 1. Upsert remote changes
                        remoteReturns.forEach { (invoice, items) ->
                            try {
                              db.inTransaction {
                                dao.mergeRemoteReturn(
                                    invoice.copy(syncStatus = SyncStatus.SYNCED).toEntity(),
                                    items.map { it.toEntity() }
                                )
                              }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: android.database.sqlite.SQLiteConstraintException) {
                                // Related data can arrive in a later snapshot; do not erase local writes.
                            }
                        }

                        // 2. Cleanup locally deleted remote records
                        val localIds = dao.getAllReturnIds()
                        localIds.forEach { localId -> if (localId !in remoteIds) dao.deleteReturnInvoiceById(localId) }

                    }
                }
        }
    }

    /** True: some belong to a sale with a queued change, and have to be looked at again. */
    private suspend fun receive(code: String, list: List<Pair<ReturnInvoice, List<ReturnItem>>>): Boolean = db.inTransaction {
        if (sync.isOutdated(list)) return@inTransaction false
        val waiting = db.saleOutboxDao().queued(code).mapTo(HashSet()) { it.aggregateId }
        val here = dao.getAllInvoicesOnce().associateBy { it.id }
        var later = false
        list.forEach { (invoice, items) ->
            val row = invoice.copy(syncStatus = SyncStatus.SYNCED).toEntity()
            when {
                invoice.originalTransactionId in waiting -> later = true
                row != here[row.id] -> dao.mergeRemoteReturn(row, items.map { it.toEntity() })
            }
        }
        val there = list.mapTo(HashSet()) { it.first.id }
        here.values.filter { it.id !in there && it.originalTransactionId !in waiting && it.syncStatus == SyncStatus.SYNCED.name }
            .forEach { dao.deleteReturnInvoiceById(it.id) }
        later
    }

    override suspend fun processReturn(
        returnInvoice: ReturnInvoice,
        items: List<ReturnItem>
    ): ReturnInvoice {

        require(items.isNotEmpty()) { "Return items are required" }
        require(items.map { it.id }.distinct().size == items.size) { "Duplicate return item IDs" }
        items.forEach { item ->
            item.validate().getOrThrow()
            require(item.returnInvoiceId == returnInvoice.id) { "Mismatched return invoice ID" }
            require(kotlin.math.abs(item.totalRefund - item.returnedQuantity * item.pricePerUnit) <= 0.000001) {
                "Refund does not match returned quantity and price"
            }
        }
        require(returnInvoice.totalRefund.isFinite() && returnInvoice.totalRefund >= 0 &&
            kotlin.math.abs(returnInvoice.totalRefund - items.sumOf { it.totalRefund }) <= 0.000001) {
            "Refund total does not match items"
        }
        val activeMerchant = if (outboxJournal == null) merchantId else activationRepo.getMerchantCode()
        require(activeMerchant.isNotBlank()) { "Merchant session ended" }
        val invoiceWithMerchant = returnInvoice.copy(merchantId = activeMerchant, syncStatus = SyncStatus.PENDING)
        val persist: suspend () -> ReturnInvoice = { db.inTransaction {
            val existing = dao.getById(returnInvoice.id)
            if (existing != null) {
                require(existing.toDomain().copy(syncStatus = SyncStatus.PENDING) == invoiceWithMerchant &&
                    dao.getReturnItems(existing.id).sortedBy { it.id } == items.map { it.toEntity() }.sortedBy { it.id }) {
                    "Return ID already exists with a different payload"
                }
                return@inTransaction existing.toDomain()
            }
            val originalTx = requireNotNull(transactionRepo.getTransactionById(returnInvoice.originalTransactionId)) {
                "Original transaction not found"
            }
            val invoiceItems = invoiceItemRepo.getItemsForTransactionOnce(originalTx.id)
            items.groupBy { it.unitId }.forEach { (unitId, requested) ->
                val sold = invoiceItems.filter { it.unitId == unitId }
                require(sold.isNotEmpty() && requested.all { item -> sold.any { it.productId == item.productId } }) {
                    "Returned unit is not part of the original invoice"
                }
                val total = sold.sumOf { it.quantity }
                val remaining = total - dao.totalReturnedForUnit(originalTx.id, unitId)
                val quantity = requested.sumOf { it.returnedQuantity }
                // Permit only arithmetic representation error, not a business quantity tolerance. The error of a small
                // rest is that of the whole quantity: of 10 kg with 9.9 returned, 0.1 is 0.0999999999999996.
                val roundingError = 4 * Math.ulp(maxOf(kotlin.math.abs(quantity), kotlin.math.abs(total)))
                require(quantity <= remaining || quantity - remaining <= roundingError) { "Returned quantity exceeds remaining sold stock" }
            }
            require(returnInvoice.totalRefund <= originalTx.amount + 0.000001) { "Refund exceeds remaining sale amount" }
            dao.insertReturnWithItems(invoiceWithMerchant.toEntity(), items.map { it.toEntity() })
            items.forEach { item ->
                // Deleted products cannot be restocked. Actual write failures must roll back the return.
                if (db.productDao().getProductIdForUnit(item.unitId) != null) {
                    stockRepo.returnStock(item.productId, item.unitId, item.returnedQuantity,
                        originalTx.id, item.productName, item.unitLabel)
                }
            }
            transactionRepo.updateTransaction(originalTx.copy(
                amount = (originalTx.amount - returnInvoice.totalRefund).coerceAtLeast(0.0),
                returnStatus = computeReturnStatus(originalTx.id, invoiceItems)
            ))
            invoiceWithMerchant
        } }
        val persisted = outboxJournal?.invoke(invoiceWithMerchant, items, persist) ?: persist()
        // Retry only the durable upload; never replay stock/cash effects.
        syncScope.launch { syncPendingReturns() }
        return persisted
    }

    override suspend fun syncPendingReturns() = uploadMutex.withLock {
        val merchantId = if (outboxJournal == null) this.merchantId else activationRepo.getMerchantCode()
        if (merchantId.isBlank() || activationRepo.getMerchantCode() != merchantId) return@withLock
        dao.getPendingReturns(merchantId).forEach { entity ->
            if (outboxJournal != null && db.saleOutboxDao().manages(entity.originalTransactionId)) return@forEach
            if (activationRepo.getMerchantCode() != merchantId) return@withLock
            try {
                sync.pushReturnInvoice(merchantId, entity.toDomain(), dao.getReturnItems(entity.id).map { it.toDomain() })
                dao.markSynced(entity.id)
            } catch (e: TimeoutCancellationException) {
                dao.markFailed(entity.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dao.markFailed(entity.id)
            }
        }
    }

    // ── ملخص الإرجاع لعرض الحالة في الـ UI ──────────────────────────
    override suspend fun getReturnSummary(
        transactionId: Long,
        invoiceItems: List<InvoiceItem>
    ): ReturnSummary {
        if (invoiceItems.isEmpty()) return ReturnSummary.NONE

        val returnedByUnit = dao.getReturnedByUnit(transactionId)
        .associate {
            it.unitId to it.total
        }

        if (returnedByUnit.isEmpty()) return ReturnSummary.NONE

        // ✅ الإصلاح المالي: حساب المبلغ المُسترد بضرب الكمية في سعر الوحدة
        val totalRefunded = invoiceItems.sumOf { item ->
            val qty = returnedByUnit[item.unitId] ?: 0.0
            qty * item.pricePerUnit
        }

        return ReturnSummary(
            // ✅ الحالة: مكتمل إذا كل صنف أُرجع بكامل كميته
            returnStatus = returnStatusOf(invoiceItems, returnedByUnit),
            totalRefunded = totalRefunded,
            returnedByUnit = returnedByUnit
        )
    }

    override fun getReturnsByTransaction(transactionId: Long): Flow<List<ReturnInvoice>> =
    dao.getReturnsByTransaction(transactionId).map {
        it.map {
            e -> e.toDomain()
        }
    }

    override suspend fun getReturnItems(returnInvoiceId: String): List<ReturnItem> =
    dao.getReturnItems(returnInvoiceId).map {
        it.toDomain()
    }

    /** ✅ الكمية المُرجَعة فعلاً لوحدة معينة — يستخدمها ReturnViewModel */
    override suspend fun getAlreadyReturnedQty(transactionId: Long, unitId: String): Double =
    dao.totalReturnedForUnit(transactionId, unitId)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun getAllReturns(): Flow<List<ReturnInvoice>> =
        (if (outboxJournal == null) dao.getAllReturns(merchantId)
         else activationRepo.observeMerchantCode().flatMapLatest { dao.getAllReturns(it) })
            .map { rows -> rows.map { it.toDomain() } }

    // ── حساب returnStatus الجديد بعد الإرجاع ─────────────────────
    private suspend fun computeReturnStatus(
        transactionId: Long,
        invoiceItems: List<InvoiceItem>
    ): TransactionReturnStatus {
        if (invoiceItems.isEmpty()) return TransactionReturnStatus.PARTIALLY_RETURNED
        return returnStatusOf(invoiceItems, dao.getReturnedByUnit(transactionId).associate { it.unitId to it.total })
    }

}
