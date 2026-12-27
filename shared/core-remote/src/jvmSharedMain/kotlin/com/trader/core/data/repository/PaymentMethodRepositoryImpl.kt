package com.trader.core.data.repository

import com.trader.core.data.local.dao.CashBoxDao
import com.trader.core.data.local.dao.CashBoxMovementDao
import com.trader.core.data.local.dao.PaymentMethodDao
import com.trader.core.data.local.entity.PaymentMethodEntity
import com.trader.core.data.remote.recoverSellerRealtime
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.domain.model.PaymentMethod
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.PaymentMethodRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class PaymentMethodRepositoryImpl(
    private val dao: PaymentMethodDao,
    private val sync: FirebaseSyncService,
    private val activationRepo: ActivationRepository,
    private val cashBoxDao: CashBoxDao,
    private val cashBoxMovementDao: CashBoxMovementDao,
    private val journal: RemoteWriteJournal = RemoteWriteJournal(null),
    /** The number of a new one; 0 lets the database count on, which only works with one device. */
    private val newId: () -> Long = { 0 },
) : PaymentMethodRepository {

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val removed = RemovedRows<Long>()

    init { startRealtimeSync() }

    private fun startRealtimeSync() {
        syncScope.launch {
          activationRepo.observeMerchantCode().distinctUntilChanged().collectLatest { code ->
            if (code.isBlank()) return@collectLatest
            coroutineScope {
                removed.startOver(journal.pending(code, KIND).filter { it.fingerprint == null }.map { it.id })
                launch { resendUnconfirmed(code) }
                sync.observePaymentMethods(code).recoverSellerRealtime().collect { list ->
                    list.forEach { removed.receive(it.id) { dao.insertPaymentMethod(PaymentMethodEntity.fromDomain(it)) } }
                }
            }
          }
        }
    }

    private suspend fun code() = activationRepo.getMerchantCode()

    override fun getAllPaymentMethods(): Flow<List<PaymentMethod>> =
        dao.getAllPaymentMethods().map { it.map(PaymentMethodEntity::toDomain) }

    override suspend fun getPaymentMethodById(id: Long) = dao.getPaymentMethodById(id)?.toDomain()

    override suspend fun insertPaymentMethod(m: PaymentMethod): Long {
        val id = dao.insertPaymentMethod(PaymentMethodEntity.fromDomain(if (m.id == 0L) m.copy(id = newId()) else m))
        push(m.copy(id = id))
        return id
    }

    override suspend fun updatePaymentMethod(m: PaymentMethod) {
        dao.updatePaymentMethod(PaymentMethodEntity.fromDomain(m))
        push(m)
    }

    override suspend fun deletePaymentMethod(m: PaymentMethod) {
        val boxId = m.id.toString()
        removed.remove(m.id) { dao.deletePaymentMethod(PaymentMethodEntity.fromDomain(m)) }
        cashBoxMovementDao.deleteByCashBoxId(boxId)
        cashBoxDao.deleteById(boxId)
        // The merchant is read now: by the time the write is sent another account may be active.
        val merchantId = code()
        syncScope.launch { bestEffort { tracked(journal.begin(merchantId, KIND, m.id, null)) { delete(it) } } }
        syncScope.launch {
            bestEffort {
                sync.deleteCashBoxMovements(merchantId, boxId)
                sync.deleteCashBox(merchantId, boxId)
            }
        }
    }

    private suspend fun push(m: PaymentMethod) {
        val merchantId = code()
        // Written down before anything else: the application can be closed at any moment, and sales will name this row.
        var entry: RemoteWriteJournal.Entry? = null
        bestEffort { entry = journal.begin(merchantId, KIND, m.id, fingerprint(m)) }
        entry?.let { syncScope.launch { bestEffort { tracked(it) { entry -> send(entry, m) } } } }
    }

    private suspend fun send(entry: RemoteWriteJournal.Entry, m: PaymentMethod) {
        sync.pushPaymentMethod(entry.merchantId, m)
        journal.confirm(entry)
    }

    private suspend fun delete(entry: RemoteWriteJournal.Entry) {
        sync.deletePaymentMethod(entry.merchantId, entry.id)
        journal.confirm(entry)
    }

    /** Writes this merchant made that never got a confirmation, for example because the app was closed offline. */
    private suspend fun resendUnconfirmed(merchantId: String) = bestEffort {
        journal.unsent(merchantId, KIND).forEach { entry ->
            val row = dao.getPaymentMethodById(entry.id)?.toDomain()
            bestEffort {
                when {
                    entry.fingerprint == null -> if (row == null) delete(entry)
                    // Another account may have reused this id since; only the content this merchant wrote is sent.
                    row != null && fingerprint(row) == entry.fingerprint -> send(entry, row)
                }
            }
        }
    }

    private fun fingerprint(m: PaymentMethod) = RemoteWriteJournal.fingerprint(m.name, m.type.name)

    private suspend fun tracked(entry: RemoteWriteJournal.Entry, send: suspend (RemoteWriteJournal.Entry) -> Unit) {
        try { send(entry) } finally { journal.release(entry) }
    }

    private suspend fun bestEffort(block: suspend () -> Unit) {
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {}
    }

    private companion object { const val KIND = "payment_method" }
}
