package com.trader.core.data.repository

import com.trader.salesmanager.sales.outbox.Corrections
import com.trader.core.data.local.dao.ProductDao
import com.trader.core.data.local.dao.StockMovementDao
import com.trader.core.data.local.entity.toEntity
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.domain.model.*
import com.trader.core.domain.repository.StockRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.trader.core.sync.SendingOrder
import kotlinx.coroutines.CancellationException
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.isInTransaction
import java.util.UUID

class StockRepositoryImpl(
    private val productDao: ProductDao,
    private val movementDao: StockMovementDao,
    private val remote: ProductFirestoreService,
    private val merchantId: String,
    private val outboxDatabase: com.trader.core.data.local.db.AppDatabase? = null,
    private val activation: com.trader.core.domain.repository.ActivationRepository? = null,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val order: SendingOrder = SendingOrder(),
    /** With it several devices work in the shop, and every change without a sale goes through the queue. */
    private val corrections: Corrections? = null
) : StockRepository {

    override fun getMovementsForProduct(productId: String, unitId: String): Flow<List<StockMovement>> =
    movementDao.getForProductUnit(productId, unitId).map {
        it.map {
            e -> e.toDomain()
        }
    }

    override fun getMovementsForTransaction(transactionId: Long): Flow<List<StockMovement>> =
    movementDao.getForTransaction(transactionId).map {
        it.map {
            e -> e.toDomain()
        }
    }

    override suspend fun deductStock(
        productId: String, unitId: String, quantity: Double,
        transactionId: Long, productName: String, unitLabel: String
    ) = applyMovement(productId, unitId, -quantity, MovementType.SALE_OUT, transactionId, productName, unitLabel)

    override suspend fun returnStock(
        productId: String, unitId: String, quantity: Double,
        transactionId: Long, productName: String, unitLabel: String
    ) = applyMovement(productId, unitId, +quantity, MovementType.RETURN_IN, transactionId, productName, unitLabel)

    override suspend fun manualAdjust(
        productId: String, unitId: String, quantity: Double,
        type: MovementType, productName: String, unitLabel: String, note: String
    ) = applyMovement(productId, unitId, quantity, type, null, productName, unitLabel, note)

    override suspend fun syncPendingMovements() {
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        if (activation != null && (merchantId.isBlank() || activation.getMerchantCode() != merchantId)) return
        if (corrections != null) return corrections.adoptEarlierOnes(merchantId)
        if (outboxDatabase?.saleOutboxDao()?.hasOutstandingFor(merchantId) == true) return
        movementDao.getPending().forEach { entity ->
            if (activation != null && entity.merchantId != merchantId) return@forEach
            if (entity.relatedTransactionId?.let { outboxDatabase?.saleOutboxDao()?.manages(it) } == true) return@forEach
            runCatching { remote.uploadMovement(merchantId, entity.toDomain()) }
                .onSuccess { movementDao.markSynced(entity.id) }
                .onFailure {
                    if (it is CancellationException) throw it
                    movementDao.markFailed(entity.id)
                }
        }
        productDao.getPendingUnits().forEach { unit ->
            runCatching {
                if (outboxDatabase != null && productDao.getById(unit.productId)?.product?.merchantId != merchantId) return@runCatching
                sendUnit(merchantId, unit.id)
            }.onFailure {
                if (it is CancellationException) throw it
                android.util.Log.e("StockSync", "syncPendingMovements unit failed", it)
            }
        }
    }

    private suspend fun sendUnit(merchantId: String, unitId: String) = order.alone {
        if (outboxDatabase?.saleOutboxDao()?.hasOutstandingFor(merchantId) == true) return@alone
        val unit = productDao.getUnit(unitId) ?: return@alone
        // The seller application sends the whole row, because a new price may be waiting in it as well.
        if (activation != null) remote.uploadUnit(merchantId, unit.toDomain())
        else remote.updateRemoteQuantity(merchantId, unitId, unit.quantityInStock, unit.productId)
        productDao.finishUnitUpload(unit)
    }

    suspend fun detectConflicts(): List<StockConflict> {
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        val conflicts = mutableListOf<StockConflict>()
        productDao.getPendingUnits().forEach { unitEntity ->
            try {
                val pid = productDao.getProductIdForUnit(unitEntity.id) ?: return@forEach
                val remoteQty = remote.getRemoteQuantity(merchantId, unitEntity.id, pid) ?: return@forEach
                val localQty = unitEntity.quantityInStock
                if (kotlin.math.abs(remoteQty - localQty) > 0.001) {
                    conflicts.add(StockConflict(unitEntity.id, "", unitEntity.unitLabel, localQty, remoteQty))
                }
            } catch (_: Exception) {}
        }
        return conflicts
    }

    suspend fun resolveConflictWithServer(unitId: String) {
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        if (outboxDatabase?.saleOutboxDao()?.hasOutstandingFor(merchantId) == true) return
        try {
            val pid = productDao.getProductIdForUnit(unitId) ?: return
            remote.getRemoteQuantity(merchantId, unitId, pid)?.let {
                productDao.updateQuantity(unitId, it)
            }
        } catch (_: Exception) {}
    }

    suspend fun resolveConflictWithLocal(unitId: String) {
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        if (outboxDatabase?.saleOutboxDao()?.hasOutstandingFor(merchantId) == true) return
        try {
            val pid = productDao.getProductIdForUnit(unitId) ?: return
            productDao.getQuantity(unitId)?.let {
                remote.updateRemoteQuantity(merchantId, unitId, it, pid)
            }
        } catch (_: Exception) {}
    }

    private suspend fun applyMovement(
        productId: String, unitId: String, delta: Double,
        type: MovementType, relatedTransactionId: Long? = null,
        productName: String, unitLabel: String, note: String = ""
    ) {
        val merchantId = activation?.getMerchantCode() ?: this.merchantId
        if (activation != null) require(merchantId.isNotBlank()) { "Merchant session ended" }
        require(delta.isFinite()) { "Stock adjustment must be finite" }
        val callerTransaction = outboxDatabase?.isInTransaction() == true
        suspend fun persistMovement(): StockMovement {
            val unit = if (corrections == null) null else productDao.getUnit(unitId)
            val currentQty = productDao.getQuantity(unitId) ?: 0.0
            val sum = currentQty + delta
            require(currentQty.isFinite() && sum.isFinite()) { "Stock quantity must remain finite" }
            // Two devices can sell the last piece at the same time. What is missing then stays missing until it is counted.
            val newQty = if (delta > 0) sum else maxOf(sum, minOf(currentQty, 0.0))
            productDao.updateQuantity(unitId, newQty)
            val movement = StockMovement(
                id = UUID.randomUUID().toString(),
                productId = productId, productName = productName,
                unitId = unitId, unitLabel = unitLabel,
                movementType = type, quantity = delta,
                quantityBefore = currentQty, quantityAfter = newQty,
                relatedTransactionId = relatedTransactionId,
                note = note, merchantId = merchantId,
                syncStatus = SyncStatus.PENDING
            )
            movementDao.insert(movement.toEntity())
            if (relatedTransactionId == null) unit?.let { corrections?.stock(merchantId, it, movement.toEntity()) }
            return movement
        }
        corrections?.adoptEarlierOnes(merchantId)
        // Seller supplies this database: serialize the read/modify/ledger write,
        // including standalone manual adjustments. Existing caller transactions nest.
        val movement = if (outboxDatabase != null) {
            outboxDatabase.inTransaction { persistMovement() }
        } else {
            persistMovement()
        }

        if (!callerTransaction && corrections == null) syncScope.launch {
            if (activation != null && (merchantId.isBlank() || activation.getMerchantCode() != merchantId)) return@launch
            if (outboxDatabase?.saleOutboxDao()?.hasOutstandingFor(merchantId) == true || relatedTransactionId?.let { outboxDatabase?.saleOutboxDao()?.manages(it) } == true) return@launch
            runCatching { remote.uploadMovement(merchantId, movement) }
                .onSuccess { movementDao.markSynced(movement.id) }
                .onFailure {
                    if (it is CancellationException) throw it
                    movementDao.markFailed(movement.id)
                }

            runCatching {
                sendUnit(merchantId, unitId)
            }.onFailure {
                if (it is CancellationException) throw it
                android.util.Log.e("StockSync", "quantity sync failed for unit=$unitId", it)
            }
        }
    }
}


data class StockConflict(
    val unitId: String,
    val productName: String,
    val unitLabel: String,
    val localQuantity: Double,
    val remoteQuantity: Double
)