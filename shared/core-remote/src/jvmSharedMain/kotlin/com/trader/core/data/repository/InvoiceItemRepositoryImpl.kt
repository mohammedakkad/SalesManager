package com.trader.core.data.repository

import com.trader.core.domain.model.SyncStatus
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.isInTransaction
import com.trader.core.data.local.dao.InvoiceItemDao
import com.trader.core.data.local.entity.toEntity
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.data.remote.recoverSellerRealtime
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.repository.InvoiceItemRepository
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class InvoiceItemRepositoryImpl(
    private val dao: InvoiceItemDao,
    private val remote: ProductFirestoreService,
    private val sync: FirebaseSyncService,
    private val merchantId: String,
    private val outboxDatabase: AppDatabase? = null,
    private val activation: com.trader.core.domain.repository.ActivationRepository? = null,
    private val takenBack: Flow<*> = emptyFlow<Unit>()
) : InvoiceItemRepository {


    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        startRealtimeSync() // ✅ أضف
    }

    // ✅ مزامنة الأصناف من Firebase Realtime Database
    private fun startRealtimeSync() {
        syncScope.launch {
          try {
            (activation?.observeMerchantCode() ?: kotlinx.coroutines.flow.flowOf(merchantId))
                .collectLatest { code ->
                    if (code.isBlank() || (activation == null && code != merchantId)) return@collectLatest
                    if (outboxDatabase != null) return@collectLatest sync.observeInvoiceItems(code).recoverSellerRealtime()
                        .receiveEach(outboxDatabase.saleOutboxDao().observeOutstanding(), takenBack) { receive(code, outboxDatabase, it) }
                    sync.observeInvoiceItems(code).recoverSellerRealtime().collect { items ->
                        items.forEach { item ->
                            if (activation != null && activation.getMerchantCode() != code) return@forEach
                            dao.insertAll(listOf(item.toEntity()))
                        }
                    }
                }
          } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
          catch (error: Exception) { android.util.Log.e("InvoiceSync", "Legacy invoice listener stopped: ${error.javaClass.simpleName}") }
        }
    }

    /** True: some lines belong to a sale with a queued change, and have to be looked at again. */
    private suspend fun receive(code: String, database: AppDatabase, list: List<InvoiceItem>): Boolean = database.inTransaction {
        if ((activation != null && activation.getMerchantCode() != code) || sync.isOutdated(list)) return@inTransaction false
        val waiting = database.saleOutboxDao().queued(code).mapTo(HashSet()) { it.aggregateId }
        val here = dao.getAllOnce().associateBy { it.id }
        val (queued, others) = list.partition { it.transactionId in waiting }
        dao.insertAll(others.map { it.copy(syncStatus = SyncStatus.SYNCED).toEntity() }.filter { it != here[it.id] })
        // A sale that another device edited has new lines instead of the old ones. One without any line on the server is
        // from a time when only this device kept them. A sale can also be removed while an older list of lines is on the way.
        val there = list.mapTo(HashSet()) { it.id }
        val sales = others.mapTo(HashSet()) { it.transactionId }
        val known = database.transactionDao().getAllIds().toHashSet() + waiting
        here.values.filter { (it.transactionId in sales || it.transactionId !in known) && it.id !in there && it.syncStatus == SyncStatus.SYNCED.name }
            .forEach { dao.deleteById(it.id) }
        queued.isNotEmpty()
    }

    override suspend fun saveItems(items: List<InvoiceItem>) {
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        dao.insertAll(items.map { it.toEntity() })
        if (outboxDatabase?.isInTransaction() != true) syncScope.launch {
            if (activation != null && activation.getMerchantCode() != merchantId) return@launch
            if (items.any { outboxDatabase?.saleOutboxDao()?.manages(it.transactionId) == true }) return@launch
            var firestoreOk = false
            var realtimeOk = false
            runCatching { remote.uploadInvoiceItems(merchantId, items) }
                .onSuccess { firestoreOk = true }
            runCatching { sync.pushInvoiceItems(merchantId, items) }
                .onSuccess { realtimeOk = true }
            if (firestoreOk && realtimeOk) {
                items.forEach { dao.markSynced(it.id) }
            }
        }
    }

    override suspend fun deleteItemsForTransaction(transactionId: Long) {
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        dao.deleteForTransaction(transactionId)
        if (outboxDatabase?.isInTransaction() != true) syncScope.launch {
            if (activation != null && activation.getMerchantCode() != merchantId) return@launch
            if (outboxDatabase?.saleOutboxDao()?.manages(transactionId) == true) return@launch
            try {
                sync.deleteInvoiceItemsForTransaction(merchantId, transactionId)
            } catch (_: Exception) {}
        }
    }



    override fun getItemsForTransaction(transactionId: Long): Flow<List<InvoiceItem>> =
    dao.getForTransaction(transactionId).map {
        it.map {
            e -> e.toDomain()
        }
    }


    override suspend fun getItemsForTransactionOnce(transactionId: Long): List<InvoiceItem> =
    dao.getForTransactionOnce(transactionId).map {
        it.toDomain()
    }


    override suspend fun syncPendingItems() {
        currentCoroutineContext().ensureActive()
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        if (activation != null && activation.getMerchantCode() != merchantId) return
        val pending = dao.getRetryable().filter { (activation == null || it.merchantId == merchantId) && outboxDatabase?.saleOutboxDao()?.manages(it.transactionId) != true }
        if (pending.isEmpty()) return

        val items = pending.map { it.toDomain() }
        var firestoreSynced = false
        var realtimeSynced = false

        try {
            remote.uploadInvoiceItems(merchantId, items)
            firestoreSynced = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) { }
        currentCoroutineContext().ensureActive()
        if (activation != null && activation.getMerchantCode() != merchantId) return
        try {
            sync.pushInvoiceItems(merchantId, items)
            realtimeSynced = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) { }
        currentCoroutineContext().ensureActive()
        if (activation != null && activation.getMerchantCode() != merchantId) return

        pending.forEach { snapshot ->
            if (outboxDatabase == null) {
                dao.finishUpload(snapshot, firestoreSynced && realtimeSynced)
            } else outboxDatabase.inTransaction {
                if (!outboxDatabase.saleOutboxDao().manages(snapshot.transactionId)) {
                    dao.finishUpload(snapshot, firestoreSynced && realtimeSynced)
                }
            }
        }
    }
}
