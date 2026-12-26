package com.trader.core.data.repository

import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.isInTransaction
import com.trader.core.data.local.dao.CashBoxDao
import com.trader.core.data.local.dao.CashBoxMovementDao
import com.trader.core.data.local.dao.PaymentMethodDao
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.recordCashBoxBalanceChange
import com.trader.core.data.local.entity.CashBoxEntity
import com.trader.core.data.local.entity.CashBoxMovementEntity
import com.trader.core.data.remote.recoverSellerRealtime
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.AdjustmentReason
import com.trader.core.domain.model.CashBox
import com.trader.core.domain.model.CashBoxMovement
import com.trader.core.domain.model.CashBoxMovementType
import com.trader.core.domain.model.SyncStatus
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.sync.SendingOrder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class CashBoxRepositoryImpl(
    private val database: AppDatabase,
    private val dao: CashBoxDao,
    private val movementDao: CashBoxMovementDao,
    private val paymentMethodDao: PaymentMethodDao,
    private val sync: FirebaseSyncService,
    private val activationRepo: ActivationRepository,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val order: SendingOrder = SendingOrder()
) : CashBoxRepository {

    private val boxMutex = Mutex()

    init {
        startRealtimeSync()
        startAutoCreation()
    }

    private suspend fun code() = activationRepo.getMerchantCode()

    private fun startRealtimeSync() {
        syncScope.launch {
            activationRepo.observeMerchantCode()
                .distinctUntilChanged()
                .collectLatest { merchantCode ->
                    if (merchantCode.isBlank()) return@collectLatest
                    // No server will ever send these boxes with their owner.
                    if (FreeUse.isFree(merchantCode)) boxMutex.withLock { dao.claimUnused(merchantCode) }
                    coroutineScope {
                        launch {
                            sync.observeCashBoxes(merchantCode).recoverSellerRealtime().collect { list ->
                                list.forEach { remote ->
                                    boxMutex.withLock {
                                      database.inTransaction {
                                        if (database.saleOutboxDao().hasOutstandingFor(merchantCode)) return@inTransaction
                                        val local = dao.getById(remote.id)
                                        if (local == null || local.syncStatus == SyncStatus.SYNCED.name) {
                                            dao.upsert(
                                                CashBoxEntity.fromDomain(
                                                    remote.copy(merchantId = merchantCode, syncStatus = SyncStatus.SYNCED)
                                                )
                                            )
                                        }
                                      }
                                    }
                                }
                            }
                        }
                        launch {
                            sync.observeCashBoxMovements(merchantCode).recoverSellerRealtime().collect { list ->
                                list.forEach { remote ->
                                    val local = movementDao.getById(remote.id)
                                    if (local == null || local.syncStatus == SyncStatus.SYNCED.name) {
                                        movementDao.insert(
                                            CashBoxMovementEntity.fromDomain(
                                                remote.copy(merchantId = merchantCode, syncStatus = SyncStatus.SYNCED)
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    private fun startAutoCreation() {
        syncScope.launch {
            paymentMethodDao.getAllPaymentMethods().collect { methods ->
                methods.forEach { method ->
                    boxMutex.withLock {
                        val existing = dao.getByPaymentMethodId(method.id)
                        when {
                            existing == null -> createBoxFor(method.id, method.name)
                            existing.paymentMethodName != method.name -> {
                                dao.upsert(
                                    existing.copy(
                                        paymentMethodName = method.name,
                                        updatedAt = System.currentTimeMillis(),
                                        syncStatus = SyncStatus.PENDING.name
                                    )
                                )
                                pushBoxAsync(existing.id)
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun createBoxFor(paymentMethodId: Long, paymentMethodName: String) {
        val merchantCode = code()
        val boxId = paymentMethodId.toString()

        val remote = if (merchantCode.isNotEmpty()) {
            // A sale may be waiting for its box. Without an answer the box starts empty, and [sendBox] asks again.
            runCatching { withTimeoutOrNull(5_000) { sync.fetchCashBox(merchantCode, boxId) } }.getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }
        } else null

        if (remote != null) {
            dao.upsert(
                CashBoxEntity.fromDomain(
                    remote.copy(merchantId = merchantCode, syncStatus = SyncStatus.SYNCED)
                )
            )
            return
        }

        val box = CashBox(
            id = boxId,
            paymentMethodId = paymentMethodId,
            paymentMethodName = paymentMethodName,
            currentBalance = 0.0,
            initialBalance = 0.0,
            initialBalanceSetAt = null,
            merchantId = merchantCode,
            syncStatus = SyncStatus.PENDING
        )
        dao.upsert(CashBoxEntity.fromDomain(box))
        pushBoxAsync(boxId)
    }

    private suspend fun ensureBoxExists(paymentMethodId: Long): CashBoxEntity? {
        val boxId = paymentMethodId.toString()
        var box = dao.getById(boxId)
        if (box == null) {
            val name = paymentMethodDao.getPaymentMethodById(paymentMethodId)?.name ?: ""
            createBoxFor(paymentMethodId, name)
            box = dao.getById(boxId)
        }
        return box
    }

    private suspend fun recordChange(
        boxId: String,
        delta: Double,
        absoluteBalance: Double?,
        type: CashBoxMovementType,
        note: String,
        relatedTransactionId: Long?,
        markAsInitial: Boolean = false
    ): String? {
        val box = dao.getById(boxId) ?: return null
        val now = System.currentTimeMillis()
        val movementId = UUID.randomUUID().toString()
        val movement = CashBoxMovementEntity(
            id = movementId,
            cashBoxId = boxId,
            paymentMethodName = box.paymentMethodName,
            type = type.name,
            amountDelta = if (absoluteBalance != null) absoluteBalance else delta,
            balanceAfter = 0.0,
            note = note,
            relatedTransactionId = relatedTransactionId,
            createdAt = now,
            merchantId = box.merchantId,
            syncStatus = SyncStatus.PENDING.name
        )

        database.recordCashBoxBalanceChange(
            boxId = boxId,
            delta = delta,
            absoluteBalance = absoluteBalance,
            updatedAt = now,
            movement = movement,
            markAsInitial = markAsInitial
        )

        pushBoxAsync(boxId)
        pushMovementAsync(movementId)
        return movementId
    }

    private suspend fun pushBoxAsync(boxId: String) {
        if (database.isInTransaction()) return
        syncScope.launch {
            val merchantCode = code()
            if (merchantCode.isNotEmpty()) sendBox(merchantCode, boxId)
        }
    }

    private suspend fun sendBox(merchantCode: String, boxId: String) = order.alone {
        if (database.saleOutboxDao().hasOutstandingFor(merchantCode)) return@alone
        val entity = dao.getById(boxId) ?: return@alone
        if (entity.merchantId.isNotBlank() && entity.merchantId != merchantCode) return@alone
        runCatching {
            // Set up here without an answer from the server: it must not replace the money that is already there.
            val there = if (entity.isUntouched()) sync.fetchCashBox(merchantCode, boxId) else null
            if (there == null) { sync.pushCashBox(merchantCode, entity.toDomain()); dao.finishUpload(entity) }
            else database.inTransaction {
                if (dao.getById(boxId) == entity) dao.upsert(CashBoxEntity.fromDomain(there.copy(merchantId = merchantCode, syncStatus = SyncStatus.SYNCED)))
            }
        }
            .onFailure { error ->
                if (error is CancellationException) throw error
                dao.markFailed(boxId)
            }
    }

    private suspend fun CashBoxEntity.isUntouched() =
        currentBalance == 0.0 && initialBalanceSetAt == null && movementDao.getByCashBoxId(id).first().isEmpty()

    private suspend fun pushMovementAsync(movementId: String) {
        if (database.isInTransaction()) return
        syncScope.launch {
            val merchantCode = code()
            if (merchantCode.isNotEmpty()) sendMovement(merchantCode, movementId)
        }
    }

    private suspend fun sendMovement(merchantCode: String, movementId: String) = order.alone {
        val queue = database.saleOutboxDao()
        if (queue.hasOutstandingFor(merchantCode)) return@alone
        val entity = movementDao.getById(movementId) ?: return@alone
        if (entity.merchantId.isNotBlank() && entity.merchantId != merchantCode) return@alone
        // The movement of a queued sale comes with the sale. Sent twice, the sale would find it there and count as a conflict.
        if (entity.relatedTransactionId?.let { queue.manages(it) } == true) return@alone
        runCatching { sync.pushCashBoxMovement(merchantCode, entity.toDomain()) }
            .onSuccess { movementDao.markSynced(movementId) }
            .onFailure { error ->
                if (error is CancellationException) throw error
                movementDao.markFailed(movementId)
            }
    }

    override fun getAllBoxes(): Flow<List<CashBox>> =
        dao.getAll().map { it.map(CashBoxEntity::toDomain) }

    override fun getAllMovements(): Flow<List<CashBoxMovement>> =
        movementDao.getAll().map { it.map(CashBoxMovementEntity::toDomain) }

    override fun getMovementsForBox(cashBoxId: String): Flow<List<CashBoxMovement>> =
        movementDao.getByCashBoxId(cashBoxId).map { it.map(CashBoxMovementEntity::toDomain) }

    override suspend fun getBoxByPaymentMethod(paymentMethodId: Long): CashBox? =
        dao.getByPaymentMethodId(paymentMethodId)?.toDomain()

    override suspend fun setInitialBalance(boxId: String, amount: Double) {
        require(amount.isFinite() && amount >= 0) { "Initial balance must be finite and nonnegative" }
        boxMutex.withLock {
            val existing = dao.getById(boxId) ?: return
            if (existing.initialBalanceSetAt != null) return
            recordChange(
                boxId = boxId,
                delta = amount,
                absoluteBalance = amount,
                type = CashBoxMovementType.INITIAL_BALANCE,
                note = "",
                relatedTransactionId = null,
                markAsInitial = true
            )
        }
    }

    override suspend fun adjustBalance(
        boxId: String,
        newAmount: Double,
        note: String?,
        reason: AdjustmentReason
    ) {
        require(newAmount.isFinite() && newAmount >= 0) { "Correction amount must be finite and nonnegative" }
        boxMutex.withLock {
            val existing = dao.getById(boxId) ?: return
            if (existing.initialBalanceSetAt == null) return
            val delta = newAmount - existing.currentBalance
            if (delta == 0.0) return
            recordChange(
                boxId = boxId,
                delta = delta,
                absoluteBalance = null,
                type = CashBoxMovementType.MANUAL_ADJUSTMENT,
                note = note.orEmpty(),
                relatedTransactionId = null
            )
        }
    }

    override suspend fun applyTransactionEffect(
        relatedTransactionId: Long?,
        oldPaymentMethodId: Long?, oldAmount: Double, oldWasPaid: Boolean,
        newPaymentMethodId: Long?, newAmount: Double, newWasPaid: Boolean
    ) {
        val recorded = mutableListOf<Pair<String, String>>()
        val deltas = mutableMapOf<Long, Double>()
        if (oldWasPaid && oldPaymentMethodId != null) {
            deltas.merge(oldPaymentMethodId, -oldAmount, Double::plus)
        }
        if (newWasPaid && newPaymentMethodId != null) {
            deltas.merge(newPaymentMethodId, newAmount, Double::plus)
        }

        boxMutex.withLock {
            val changes = deltas.filterValues { it != 0.0 }
            // Provisioning may fetch a remote box; keep network I/O outside the Room transaction.
            changes.keys.forEach { ensureBoxExists(it) }
            database.inTransaction {
                changes.forEach { (paymentMethodId, delta) ->
                    val boxId = paymentMethodId.toString()
                    val movementId = recordChange(
                        boxId = boxId,
                        delta = delta,
                        absoluteBalance = null,
                        type = CashBoxMovementType.TRANSACTION_EFFECT,
                        note = "",
                        relatedTransactionId = relatedTransactionId
                    )
                    if (movementId != null) recorded += boxId to movementId
                }
            }
        }
        // A standalone caller owns this commit; an outer sale/return transaction owns its outbox dispatch.
        if (!database.isInTransaction()) recorded.forEach { (boxId, movementId) ->
            pushBoxAsync(boxId)
            pushMovementAsync(movementId)
        }
    }

    override suspend fun syncPendingBoxes() {
        val merchantCode = code()
        if (database.saleOutboxDao().hasOutstandingFor(merchantCode)) return
        if (merchantCode.isEmpty()) return
        dao.getPending().forEach { sendBox(merchantCode, it.id) }
        movementDao.getPending().forEach { sendMovement(merchantCode, it.id) }
    }
}
