package com.trader.core.data.repository

import com.trader.core.data.local.dao.CustomerDao
import com.trader.core.data.local.dao.TransactionDao
import com.trader.core.data.local.entity.CustomerEntity
import com.trader.core.data.remote.recoverSellerRealtime
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.domain.model.Customer
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.CustomerRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.trader.core.domain.model.SyncStatus

class CustomerRepositoryImpl(
    private val dao: CustomerDao,
    private val transactionDao: TransactionDao,
    private val sync: FirebaseSyncService,
    private val activationRepo: ActivationRepository,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val journal: RemoteWriteJournal = RemoteWriteJournal(null),
    private val sendMovedSales: suspend () -> Unit = {},
    /** The number of a new customer; 0 lets the database count on, which only works with one device. */
    private val newId: () -> Long = { 0 },
) : CustomerRepository {

    private val removed = RemovedRows<Long>()

    init {
        startRealtimeSync()
    }

    private fun startRealtimeSync() {
        syncScope.launch {
            activationRepo.observeMerchantCode()
            .distinctUntilChanged()
            .collectLatest {
                code -> coroutineScope {
                // collectLatest cancels the previous merchant listener even on logout.
                if (code.isBlank()) return@coroutineScope
                removed.startOver(journal.pending(code, KIND).filter { it.fingerprint == null }.map { it.id })
                launch { resendUnconfirmed(code) }
                sync.observeCustomers(code).recoverSellerRealtime().collect {
                    list ->
                    list.forEach {
                        if (it.id != -1L) removed.receive(it.id) { dao.mergeSyncedCustomer(CustomerEntity.fromDomain(it)) }
                    }
                }
            }
            }
        }
    }

    private suspend fun code() = activationRepo.getMerchantCode()

    override fun getAllCustomers() =
    dao.getAllCustomers().map {
        it.map(CustomerEntity::toDomain)
    }

    override fun searchCustomers(q: String) =
    dao.searchCustomers(q).map {
        it.map(CustomerEntity::toDomain)
    }

    override suspend fun getCustomerById(id: Long) = dao.getCustomerById(id)?.toDomain()

    // ✅ مشكلة 1: التحقق من تكرار الهاتف
    override suspend fun getPhoneConflict(phone: String, excludeId: Long): String? {
        if (phone.isBlank()) return null
        return dao.getByPhone(phone, excludeId)?.name
    }

    // ✅ مشكلة 3: عدد العمليات المرتبطة
    override suspend fun getTransactionCount(customerId: Long): Int =
    dao.getTransactionCount(customerId)

    override suspend fun insertCustomer(c: Customer): Long {
        val entity = CustomerEntity.fromDomain(c.copy(id = if (c.id == 0L) newId() else c.id, syncStatus = SyncStatus.PENDING))
        val id = dao.insertCustomer(entity)
        push(c.copy(id = id))
        return id
    }

    override suspend fun updateCustomer(c: Customer) {
        dao.updateCustomer(CustomerEntity.fromDomain(c.copy(syncStatus = SyncStatus.PENDING)))
        push(c)
    }

    override suspend fun deleteCustomer(c: Customer) {
        if (c.id == -1L) return
        // ✅ تحويل العمليات للزبون الزائر قبل الحذف — يمنع CASCADE DELETE
        transactionDao.reassignToVisitor(c.id)
        removed.remove(c.id) { dao.deleteCustomer(CustomerEntity.fromDomain(c)) }
        // The merchant is read now: by the time the write is sent another account may be active.
        val merchantId = code()
        syncScope.launch { bestEffort { tracked(journal.begin(merchantId, KIND, c.id, null)) { delete(it) } } }
        syncScope.launch { bestEffort { sendMovedSales() } }
    }

    private suspend fun push(c: Customer) {
        val merchantId = code()
        // Written down before anything else: the application can be closed at any moment, and sales will name this row.
        var entry: RemoteWriteJournal.Entry? = null
        bestEffort { entry = journal.begin(merchantId, KIND, c.id, fingerprint(c)) }
        entry?.let { syncScope.launch { bestEffort { tracked(it) { entry -> send(entry, c) } } } }
    }

    /** The row counts as synced only when the server confirmed its latest content. */
    private suspend fun send(entry: RemoteWriteJournal.Entry, c: Customer) {
        sync.pushCustomer(entry.merchantId, c)
        if (journal.confirm(entry)) dao.markCustomerSynced(c.id)
    }

    private suspend fun delete(entry: RemoteWriteJournal.Entry) {
        sync.deleteCustomer(entry.merchantId, entry.id)
        journal.confirm(entry)
    }

    /** Writes this merchant made that never got a confirmation, for example because the app was closed offline. */
    private suspend fun resendUnconfirmed(merchantId: String) = bestEffort {
        journal.unsent(merchantId, KIND).forEach { entry ->
            val row = dao.getCustomerById(entry.id)?.toDomain()
            bestEffort {
                when {
                    entry.fingerprint == null -> if (row == null) delete(entry)
                    // Another account may have reused this id since; only the content this merchant wrote is sent.
                    row != null && fingerprint(row) == entry.fingerprint -> send(entry, row)
                }
            }
        }
    }

    private fun fingerprint(c: Customer) = RemoteWriteJournal.fingerprint(c.name, c.phone, c.createdAt)

    private suspend fun tracked(entry: RemoteWriteJournal.Entry, send: suspend (RemoteWriteJournal.Entry) -> Unit) {
        try { send(entry) } finally { journal.release(entry) }
    }

    private suspend fun bestEffort(block: suspend () -> Unit) {
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {}
    }

    private companion object { const val KIND = "customer" }
}
