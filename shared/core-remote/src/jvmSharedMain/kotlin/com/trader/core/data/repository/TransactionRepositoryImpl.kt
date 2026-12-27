package com.trader.core.data.repository

import com.trader.salesmanager.sales.SaleNumbers
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.isInTransaction
import com.trader.core.data.local.dao.*
import com.trader.core.data.local.entity.TransactionEntity
import com.trader.core.data.remote.recoverSellerRealtime
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.InvoiceItemRepository
import com.trader.core.domain.repository.StockRepository
import com.trader.core.domain.repository.TransactionRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import com.trader.core.domain.model.SyncStatus


class TransactionRepositoryImpl(
    private val transactionDao: TransactionDao,
    private val customerDao: CustomerDao,
    private val paymentMethodDao: PaymentMethodDao,
    private val sync: FirebaseSyncService,
    private val activationRepo: ActivationRepository,
    private val invoiceItemRepo: InvoiceItemRepository,
    private val stockRepo: StockRepository,
    private val cashBoxRepo: CashBoxRepository,
    private val returnDao: ReturnDao,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val outboxDatabase: AppDatabase? = null,
    private val numbers: SaleNumbers? = null,
    private val takenBack: Flow<*> = emptyFlow<Unit>()
) : TransactionRepository {


    init {
        startRealtimeSync()
    }

    /**
     * FIX: Watch for merchant code via Flow instead of reading once.
     * Previously: read code once in init → empty on fresh install → sync never starts.
     * Now: waits until a non-empty code is emitted (happens right after activation),
     *      then starts the realtime Firebase listener.
     * If the user deactivates (code → ""), the sync collector is cancelled automatically.
     */
    private fun startRealtimeSync() {
        syncScope.launch {
            activationRepo.observeMerchantCode().distinctUntilChanged().collectLatest { merchant ->
                if (merchant.isBlank()) return@collectLatest
                if (outboxDatabase != null) return@collectLatest receiveAll(merchant, outboxDatabase)
                sync.observeTransactions(merchant).recoverSellerRealtime().collect { list ->
                    list.forEach { remote ->
                        val existing = transactionDao.getTransactionById(remote.id)
                        if (existing == null || existing.syncStatus == SyncStatus.SYNCED.name) {
                            try { transactionDao.insertTransaction(TransactionEntity.fromDomain(remote.copy(syncStatus = SyncStatus.SYNCED))) }
                            catch (missingParent: android.database.sqlite.SQLiteConstraintException) { /* A later customer snapshot can resolve this. */ }
                        }
                    }
                    val remoteIds = list.map { it.id }.toSet()
                    transactionDao.getAllIds().filter { it !in remoteIds }.forEach { id ->
                        val local = transactionDao.getTransactionById(id)
                        if (local?.syncStatus == SyncStatus.SYNCED.name) deleteTransactionLocally(local.enrich(), syncRemote = false)
                    }
                }
            }
        }
    }

    /** A sale that waits for its customer is taken over once the customer is here, one with a queued change once that is sent. */
    private suspend fun receiveAll(merchant: String, database: AppDatabase) = coroutineScope {
        launch { removeOldLines(merchant, database) }
        val again = merge(database.saleOutboxDao().observeOutstanding(), database.customerDao().getAllCustomers())
        sync.observeTransactions(merchant).recoverSellerRealtime().receiveEach(again, takenBack) { list -> receive(merchant, database, list) }
    }

    /** Another device can take every line out of a sale. The list of all lines does not show that, because old sales are missing in it. */
    private suspend fun removeOldLines(merchant: String, database: AppDatabase) {
        val lines = database.invoiceItemDao()
        val kept = HashSet<Long>()
        lines.observeSalesWithOldLines().distinctUntilChanged().collectLatest { sales ->
            var left = sales - kept
            while (left.isNotEmpty()) {
                left = left.filter { sale ->
                    val without = try { sync.isSaleWithoutLines(merchant, sale) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { false }
                    if (without == false) return@filter true // another change is on the way
                    if (without == null) kept += sale else database.inTransaction {
                        val row = transactionDao.getTransactionById(sale)
                        if (row?.syncStatus == SyncStatus.SYNCED.name && !row.hasItems && database.saleOutboxDao().queued(merchant).none { it.aggregateId == sale }) lines.deleteForTransaction(sale)
                    }
                    false
                }
                if (left.isNotEmpty()) delay(30_000)
            }
        }
    }

    private suspend fun receive(merchant: String, database: AppDatabase, list: List<Transaction>): Boolean {
        var later = false
        val gone = database.inTransaction {
            if (sync.isOutdated(list)) return@inTransaction emptyList()
            val waiting = database.saleOutboxDao().queued(merchant).mapTo(HashSet()) { it.aggregateId }
            val here = transactionDao.getAllOnce().associateBy { it.id }
            val customers = customerDao.getAllOnce().mapTo(HashSet()) { it.id }
            numbers?.received(merchant, list.map { it.id }.filter { it !in here && it !in waiting })
            list.forEach { remote ->
                val local = here[remote.id]
                if (remote.id in waiting) { later = true; return@forEach }
                val row = TransactionEntity.fromDomain(remote.copy(syncStatus = SyncStatus.SYNCED))
                // One that was missing on the server is there again.
                if (row == local || (local != null && local.syncStatus != SyncStatus.SYNCED.name && local.syncStatus != SyncStatus.CONFLICT.name)) return@forEach
                if (row.customerId in customers) transactionDao.insertTransaction(row) else later = true
            }
            val there = list.mapTo(HashSet()) { it.id }
            here.values.filter { it.id !in there && it.id !in waiting && it.syncStatus == SyncStatus.SYNCED.name }
        }
        gone.forEach { sale ->
            // Only a deletion leaves a trace. Anything else is a loss on the server, and must not be repeated here.
            val deleted = try { sync.isDeletedSale(merchant, sale.id) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { later = true; return@forEach }
            database.inTransaction {
                if (transactionDao.getTransactionById(sale.id) != sale || database.saleOutboxDao().queued(merchant).any { it.aggregateId == sale.id }) return@inTransaction
                if (!deleted) return@inTransaction transactionDao.markConflicting(sale.id)
                // The other device gave the goods and the money back, and both arrive as any stock and money do.
                returnDao.deleteForTransaction(sale.id)
                database.invoiceItemDao().deleteForTransaction(sale.id)
                transactionDao.deleteById(sale.id)
            }
        }
        return later
    }

    private suspend fun code() = activationRepo.getMerchantCode()

    private suspend fun TransactionEntity.enrich() = toDomain(
        customerName = customerDao.getCustomerById(customerId)?.name ?: "",
        paymentMethodName = paymentMethodId?.let {
            paymentMethodDao.getPaymentMethodById(it)?.name
        } ?: ""
    )

    /** The names of a list are read together: a query for each sale makes years of sales wait. */
    private suspend fun List<TransactionEntity>.enrichAll(): List<Transaction> {
        val ids = mapTo(HashSet()) { it.customerId }
        val customers = if (ids.size > 50) customerDao.getAllOnce().associate { it.id to it.name }
        else ids.associateWith { customerDao.getCustomerById(it)?.name }
        val methods = mapNotNullTo(HashSet()) { it.paymentMethodId }.associateWith { paymentMethodDao.getPaymentMethodById(it)?.name }
        return map { it.toDomain(customerName = customers[it.customerId] ?: "", paymentMethodName = methods[it.paymentMethodId] ?: "") }
    }

    override fun getAllTransactions(): Flow<List<Transaction>> =
    transactionDao.getAllTransactions().map { it.enrichAll() }

    override fun observeRecentTransactions(limit: Int): Flow<List<Transaction>> =
    transactionDao.observeRecentTransactions(limit).map { it.enrichAll() }

    override fun getTransactionsByCustomer(cid: Long) =
    transactionDao.getTransactionsByCustomer(cid).map { it.enrichAll() }

    override fun getTransactionsByDate(s: Long, e: Long) =
    transactionDao.getTransactionsByDate(s, e).map { it.enrichAll() }

    override fun getUnpaidTransactions() =
    transactionDao.getUnpaidTransactions().map { it.enrichAll() }

    override suspend fun getTransactionById(id: Long) = transactionDao.getTransactionById(id)?.enrich()

    // ✅ مشكلة 5: Flow مستمر بدلاً من قراءة آنية — يُحدِّث شاشة التفاصيل فوراً عند أي تغيير
    override fun observeTransactionById(id: Long): Flow<Transaction?> =
    transactionDao.observeTransactionById(id).map {
        it?.enrich()
    }

    override suspend fun insertTransaction(t: Transaction): Long {
        val entity = TransactionEntity.fromDomain(t.copy(syncStatus = SyncStatus.PENDING))
        val id = transactionDao.insertTransaction(entity)
        cashBoxRepo.applyTransactionEffect(
            relatedTransactionId = id,
            oldPaymentMethodId = null, oldAmount = 0.0, oldWasPaid = false,
            newPaymentMethodId = t.paymentMethodId, newAmount = t.amount, newWasPaid = t.isPaid
        )
        if (outboxDatabase?.isInTransaction() != true) syncScope.launch {
            if (outboxDatabase?.saleOutboxDao()?.manages(id) == true) return@launch
            runCatching { sync.pushTransaction(code(), t.copy(id = id)) }
                .onSuccess { transactionDao.markSynced(id) }
                .onFailure { transactionDao.markFailed(id) }
        }
        return id
    }

    override suspend fun updateTransaction(t: Transaction) {
        val old = transactionDao.getTransactionById(t.id)
        transactionDao.updateTransaction(
            TransactionEntity.fromDomain(t.copy(syncStatus = SyncStatus.PENDING))
        )
        cashBoxRepo.applyTransactionEffect(
            relatedTransactionId = t.id,
            oldPaymentMethodId = old?.paymentMethodId,
            oldAmount = old?.amount ?: 0.0,
            oldWasPaid = old?.isPaid ?: false,
            newPaymentMethodId = t.paymentMethodId,
            newAmount = t.amount,
            newWasPaid = t.isPaid
        )
        if (outboxDatabase?.isInTransaction() != true) syncScope.launch {
            if (outboxDatabase?.saleOutboxDao()?.manages(t.id) == true) return@launch
            runCatching {
                sync.pushTransaction(code(), t)
                delay(600)
            }
                .onSuccess { transactionDao.markSynced(t.id) }
                .onFailure { transactionDao.markFailed(t.id) }
        }
    }

    override suspend fun syncPendingTransactions() {
        val merchantCode = code()
        if (merchantCode.isEmpty()) return
        val queue = outboxDatabase?.saleOutboxDao()
        transactionDao.getWaitingOnce()
            .forEach { entity ->
                val queued = queue?.manages(entity.id) == true
                // The queue sends such a sale. What still waits when the queue is empty is a sale of a removed customer.
                if (queued && queue?.hasOutstandingFor(merchantCode) == true) return@forEach
                runCatching {
                    if (queued) sync.pushSaleCustomer(merchantCode, entity.id, entity.customerId)
                    else sync.pushTransaction(merchantCode, entity.enrich())
                }
                    .onSuccess { transactionDao.finishUpload(entity, true) }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        transactionDao.finishUpload(entity, false)
                    }
            }
    }

    override suspend fun deleteTransaction(t: Transaction) {
        deleteTransactionLocally(t, syncRemote = true)
    }

    private suspend fun deleteTransactionLocally(t: Transaction, syncRemote: Boolean) {
        val items = invoiceItemRepo.getItemsForTransactionOnce(t.id)
        val returnedByUnit = returnDao.getReturnedByUnit(t.id).associate { it.unitId to it.total }
        items.groupBy { it.unitId }.forEach { (unitId, lines) ->
            val remaining = (lines.sumOf { it.quantity } - (returnedByUnit[unitId] ?: 0.0)).coerceAtLeast(0.0)
            if (remaining > 0) {
                val item = lines.first()
                stockRepo.returnStock(item.productId, unitId, remaining, t.id, item.productName, item.unitLabel)
            }
        }
        returnDao.deleteForTransaction(t.id)
        invoiceItemRepo.deleteItemsForTransaction(t.id)
        transactionDao.deleteTransaction(TransactionEntity.fromDomain(t))
        cashBoxRepo.applyTransactionEffect(
            relatedTransactionId = t.id,
            oldPaymentMethodId = t.paymentMethodId, oldAmount = t.amount, oldWasPaid = t.isPaid,
            newPaymentMethodId = null, newAmount = 0.0, newWasPaid = false
        )
        if (syncRemote) {
            syncScope.launch {
                try {
                    sync.deleteTransaction(code(), t.id)
                } catch (_: Exception) {}
            }
        }
    }

    override suspend fun getTotalAmountByDate(s: Long, e: Long) = transactionDao.getTotalAmountByDate(s, e)
    override suspend fun getPaidAmountByDate(s: Long, e: Long) = transactionDao.getPaidAmountByDate(s, e)
    override suspend fun getUnpaidAmountByCustomer(cid: Long) = transactionDao.getUnpaidAmountByCustomer(cid)
    override suspend fun getUnpaidAmountBeforeTransaction(
        customerId: Long,
        transactionDate: Long,
        transactionId: Long
    ) = transactionDao.getUnpaidAmountBeforeTransaction(customerId, transactionDate, transactionId)
}
