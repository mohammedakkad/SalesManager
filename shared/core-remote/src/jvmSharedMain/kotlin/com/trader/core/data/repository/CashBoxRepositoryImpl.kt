package com.trader.core.data.repository

import com.trader.salesmanager.sales.outbox.exactSum
import com.trader.salesmanager.sales.outbox.WaitingChanges
import com.trader.salesmanager.sales.outbox.Corrections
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
    private val order: SendingOrder = SendingOrder(),
    /** With it several devices work in the shop: corrected money goes through the queue, and what others change arrives. */
    private val corrections: Corrections? = null
) : CashBoxRepository {

    private val boxMutex = Mutex()
    private val waitingChanges = WaitingChanges(database)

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
                    if (corrections != null) return@collectLatest receiveAll(merchantCode, corrections)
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

    private suspend fun receiveAll(merchantCode: String, corrections: Corrections) = coroutineScope {
        corrections.adoptEarlierOnes(merchantCode)
        val queue = database.saleOutboxDao().observeOutstanding()
        launch { sync.observeCashBoxes(merchantCode).recoverSellerRealtime().receiveEach(queue) { receiveBoxes(merchantCode, it) } }
        launch { sync.observeCashBoxMovements(merchantCode).recoverSellerRealtime().receiveEach(queue) { receiveMovements(merchantCode, it) } }
        Unit
    }

    /** The money is what the server has together with what is still queued here. True: some have to be looked at again. */
    private suspend fun receiveBoxes(merchantCode: String, list: List<CashBox>): Boolean = database.inTransaction {
        if (sync.isOutdated(list)) false else takeBoxes(merchantCode, list)
    }

    private suspend fun takeBoxes(merchantCode: String, list: List<CashBox>): Boolean {
        val waiting = waitingChanges.of(merchantCode)
        var later = false
        list.forEach { remote ->
            if (waiting.isUnsure("cash_boxes/${remote.id}")) { later = true; return@forEach }
            val local = dao.getById(remote.id)
            val queued = waiting.money[remote.id]
            // Its payment method got another name here, and the server does not know it yet.
            val renamed = local != null && queued == null && local.syncStatus != SyncStatus.SYNCED.name && local.paymentMethodName != remote.paymentMethodName
            val row = CashBoxEntity.fromDomain(remote.copy(merchantId = merchantCode,
                syncStatus = if (queued != null || renamed) SyncStatus.PENDING else SyncStatus.SYNCED))
            val counted = if (queued != null && remote.initialBalanceSetAt == null) local else null
            val received = row.copy(
                currentBalance = exactSum(row.currentBalance, queued ?: 0.0),
                paymentMethodName = if (renamed) local.paymentMethodName else row.paymentMethodName,
                initialBalance = counted?.initialBalance ?: row.initialBalance,
                initialBalanceSetAt = counted?.initialBalanceSetAt ?: row.initialBalanceSetAt)
            if (received != local) dao.upsert(received)
        }
        return later
    }

    private suspend fun receiveMovements(merchantCode: String, list: List<CashBoxMovement>): Boolean = database.inTransaction {
        if (sync.isOutdated(list)) return@inTransaction false
        val here = movementDao.getAllOnce().associateBy { it.id }
        var later = false
        movementDao.insertAll(list.mapNotNull { remote ->
            val row = CashBoxMovementEntity.fromDomain(remote.copy(merchantId = merchantCode, syncStatus = SyncStatus.SYNCED))
            val local = here[row.id]
            if (local != null && local.syncStatus != SyncStatus.SYNCED.name) { later = true; null } else row.takeIf { it != local }
        })
        later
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

        val merchantCode = if (corrections != null && relatedTransactionId == null) code().ifBlank { null } else null
        merchantCode?.let { corrections?.adoptEarlierOnes(it) }
        database.inTransaction {
            val before = dao.getById(boxId)
            database.recordCashBoxBalanceChange(
                boxId = boxId,
                delta = delta,
                absoluteBalance = absoluteBalance,
                updatedAt = now,
                movement = movement,
                markAsInitial = markAsInitial
            )
            if (merchantCode != null && before != null) corrections?.money(merchantCode, before, movementId)
        }
        if (merchantCode != null) return movementId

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
        if (corrections != null) return@alone sendDetails(merchantCode, entity)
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

    /** No sale waits now, so what the server answers is all that there is. */
    private suspend fun sendDetails(merchantCode: String, entity: CashBoxEntity) {
        if (entity.syncStatus == SyncStatus.SYNCED.name) return
        try {
            val there = sync.uploadCashBox(merchantCode, entity.toDomain())
            database.inTransaction {
                if (dao.getById(entity.id) == entity && !database.saleOutboxDao().hasOutstandingFor(merchantCode)) takeBoxes(merchantCode, listOf(there))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (dao.getById(entity.id) == entity) dao.markFailed(entity.id)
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
        if (corrections != null) return@alone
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

        suspend fun apply() {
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
        // Nobody else writes during a transaction. Whoever holds the lock would wait for its end, and it for the lock.
        if (database.isInTransaction()) apply() else boxMutex.withLock { apply() }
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
