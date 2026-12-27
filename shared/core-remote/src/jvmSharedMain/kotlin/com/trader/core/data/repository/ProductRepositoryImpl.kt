package com.trader.core.data.repository

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import com.trader.salesmanager.sales.outbox.unitPath
import com.trader.salesmanager.sales.outbox.receiveStock
import com.trader.salesmanager.sales.outbox.exactSum
import com.trader.salesmanager.sales.outbox.WaitingChanges
import com.trader.salesmanager.sales.outbox.Corrections
import com.trader.core.data.local.dao.ProductDao
import com.trader.core.data.local.dao.ProductWithUnitsRelation
import com.trader.core.data.local.entity.toEntity
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.domain.model.*
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.ProductRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import com.trader.core.data.remote.recoverSellerRealtime
import java.util.UUID
import com.trader.core.sync.SendingOrder
import com.trader.core.util.ConnectivityStatus
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.upsertProductWithUnitsAndClean

class ProductRepositoryImpl(
    private val dao: ProductDao,
    private val database: AppDatabase,
    private val remote: ProductFirestoreService,
    private val activationRepo: ActivationRepository,
    private val networkMonitor: ConnectivityStatus,
    private val useOutboxFence: Boolean = false,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val order: SendingOrder = SendingOrder(),
    /** With it several devices work in the shop: a new quantity goes through the queue, and what others change arrives. */
    private val corrections: Corrections? = null
) : ProductRepository {

    private val removed = RemovedRows<String>()
    private val waitingChanges = WaitingChanges(database)

    init {
        startRealtimeSync()
        startPendingSyncOnReconnect()
    }

    private fun startPendingSyncOnReconnect() {
        syncScope.launch {
            networkMonitor.isOnlineFlow
            .filter {
                it
            }
            .collect {
                syncPendingProducts()
            }
        }
        // What was saved while sales were queued waits for them, not for the next connection.
        if (useOutboxFence) syncScope.launch {
            database.saleOutboxDao().observeOutstanding().map { it == 0 }.distinctUntilChanged().drop(1).filter { it }.collect { syncPendingProducts() }
        }
        // The network can be there before the server is, and then nothing tells that sending works again.
        if (corrections != null) syncScope.launch {
            dao.observePendingCount().distinctUntilChanged().collectLatest { count ->
                while (count > 0) { delay(RETRY_MILLIS); syncPendingProducts() }
            }
        }
    }

    private fun startRealtimeSync() {
        syncScope.launch {
            activationRepo.observeMerchantCode()
            .distinctUntilChanged()
            .collectLatest {
                code ->
                if (code.isBlank()) return@collectLatest
                removed.startOver()
                if (corrections != null) return@collectLatest receiveAll(code, corrections)
                remote.observeProducts(code).recoverSellerRealtime().collect {
                    remoteProducts ->
                  coroutineScope {
                    remoteProducts.forEach {
                        remoteProduct ->
                        launch {
                            val local = dao.getById(remoteProduct.id)
                            // ✅ updatedAt كافٍ وحده:
                            // - إذا تطابق → نفس الإصدار (سواء PENDING أو SYNCED) → تجاهل
                            // - شرط syncStatus كان يُبطل الـ guard: الصنف يُرفع محلياً
                            //   بـ PENDING، فيُطلق Firestore قبل markSynced → guard يفشل
                            //   → fetchUnitsForProduct لكل صنف رغم عدم تغيره
                            val isUnchanged = local != null &&
                            local.product.updatedAt == remoteProduct.updatedAt
                            if (isUnchanged) return@launch

                            val sequenceBefore = if (useOutboxFence) database.saleOutboxDao().latestSequence() else 0
                            if (useOutboxFence && database.saleOutboxDao().hasOutstandingFor(code)) return@launch
                            val units = try {
                                remote.fetchUnitsForProduct(code, remoteProduct.id)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                return@launch
                            }
                            removed.receive(remoteProduct.id) { database.inTransaction {
                                if (activationRepo.getMerchantCode() != code) return@inTransaction
                                if (useOutboxFence && (database.saleOutboxDao().hasOutstandingFor(code) || database.saleOutboxDao().latestSequence() != sequenceBefore)) return@inTransaction
                                when {
                                    units.isNotEmpty() -> database.upsertProductWithUnitsAndClean(remoteProduct.toEntity(), units.map { it.toEntity() })
                                    local == null -> dao.insertProduct(remoteProduct.toEntity())
                                }
                            } }
                        }
                    }
                  }
                }
            }
        }
    }

    private suspend fun receiveAll(code: String, corrections: Corrections) {
        corrections.adoptEarlierOnes(code)
        val reading = Semaphore(8)
        remote.observeProducts(code).recoverSellerRealtime().receiveEach(database.saleOutboxDao().observeOutstanding()) { list ->
            val waits = AtomicBoolean()
            coroutineScope {
                list.forEach { product -> launch { reading.withPermit { if (!receive(code, product)) waits.set(true) } } }
            }
            waits.get()
        }
    }

    /**
     * Every change of a product or its stock gives the product another time, so an equal one means that there is nothing
     * new. The stock is what the server has together with what is still queued here. False: it has to be looked at again.
     */
    private suspend fun receive(code: String, product: Product): Boolean {
        if (dao.getById(product.id)?.product?.updatedAt == product.updatedAt) return true
        val before = database.inTransaction { waitingChanges.of(code) }
        val units = try {
            remote.fetchCurrentUnits(code, product.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return false
        }
        var taken = true
        removed.receive(product.id) { database.inTransaction {
            if (activationRepo.getMerchantCode() != code) return@inTransaction
            val waiting = waitingChanges.of(code)
            if (!waiting.isStill(before) || units.any { waiting.isUnsure(unitPath(product.id, it.id)) }) { taken = false; return@inTransaction }
            val local = dao.getById(product.id)?.product
            when {
                // Its new name or price is on the way and will replace what the server has. Only the stock is newer there.
                local?.syncStatus == SyncStatus.PENDING.name -> units.forEach { database.receiveStock(it.id, it.quantityInStock, waiting) }
                units.isNotEmpty() -> database.upsertProductWithUnitsAndClean(product.toEntity(), units.map {
                    it.copy(quantityInStock = exactSum(it.quantityInStock, waiting.stock[it.id] ?: 0.0),
                        syncStatus = if (it.id in waiting.stock) SyncStatus.PENDING else SyncStatus.SYNCED).toEntity()
                })
                // An earlier version of the application sends the product first. Its units follow without another sign.
                local == null -> { dao.insertProduct(product.copy(updatedAt = 0).toEntity()); taken = false }
            }
        } }
        return taken
    }

    private suspend fun merchantId(): String = activationRepo.getMerchantCode()

    override fun getAllProducts(): Flow<List<ProductWithUnits>> =
    dao.getAllWithUnits()
    .map {
        entities -> entities.map {
            it.toDomainWithUnits()
        }
    }
    .distinctUntilChanged()

    override fun searchProducts(query: String): Flow<List<ProductWithUnits>> =
    dao.searchWithUnits(query).map {
        list -> list.map {
            it.toDomainWithUnits()
        }
    }

    override fun getLowStockProducts(): Flow<List<ProductWithUnits>> =
    getAllProducts().map {
        list -> list.filter {
            it.isLowStock
        }
    }

    override fun getOutOfStockProducts(): Flow<List<ProductWithUnits>> =
    getAllProducts().map {
        list -> list.filter {
            it.isOutOfStock
        }
    }

    override suspend fun getProductByBarcode(barcode: String): ProductWithUnits? =
    dao.getByBarcode(barcode)?.toDomainWithUnits()

    override suspend fun getProductById(id: String): ProductWithUnits? =
    dao.getById(id)?.toDomainWithUnits()

    override suspend fun getBarcodeConflict(barcode: String, excludeProductId: String?): String? {
        if (barcode.isBlank()) return null
        val existing = dao.getByBarcode(barcode) ?: return null
        if (existing.product.id == excludeProductId) return null
        return existing.product.name
    }

    override suspend fun saveProduct(
        product: Product,
        units: List<ProductUnit>,
        deletedUnitIds: Set<String>
    ): String {
        val id = product.id.ifEmpty {
            UUID.randomUUID().toString()
        }
        val now = System.currentTimeMillis()
        val mid = merchantId()

        val productToSave = product.copy(
            id = id,
            merchantId = mid,
            createdAt = if (product.createdAt == 0L) now else product.createdAt,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING
        )
        val unitsToSave = units.mapIndexed {
            index, unit ->
            unit.copy(
                id = unit.id.ifEmpty {
                    UUID.randomUUID().toString()
                },
                productId = id,
                isDefault = if (units.any {
                    it.isDefault
                }) unit.isDefault else index == 0,
                createdAt = if (unit.createdAt == 0L) now else unit.createdAt,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING
            )
        }

        corrections?.adoptEarlierOnes(mid)
        database.inTransaction {
            val before = if (corrections == null) emptyList() else dao.getUnitsForProduct(id)
            database.upsertProductWithUnitsAndClean(
                productToSave.toEntity(),
                unitsToSave.map {
                    it.toEntity()
                }
            )
            before.forEach { corrections?.stock(mid, it, null) }
        }

        // ✅ كل صف يُعلَّم كمتزامن فور رفعه، فيختفي badge "جاري مزامنة" دون انتظار البقية
        syncInBackground(mid) {
            sendProduct(mid, id)
            if (corrections == null) unitsToSave.forEach { sendUnit(mid, it.id) }
        }
        if (deletedUnitIds.isNotEmpty()) deleteInBackground(mid) {
            if (corrections != null) remote.deleteUnits(mid, id, deletedUnitIds)
            else deletedUnitIds.forEach {
                unitId ->
                try {
                    remote.deleteUnit(mid, unitId, id)
                } catch (_: Exception) {}
            }
        }

        return id
    }

    override suspend fun updateProduct(product: Product) {
        val mid = merchantId()
        val updated = product.copy(updatedAt = System.currentTimeMillis(), syncStatus = SyncStatus.PENDING)
        dao.updateProduct(updated.toEntity())
        syncInBackground(mid) {
            sendProduct(mid, updated.id)
        }
    }

    override suspend fun deleteProduct(productId: String) {
        val mid = merchantId()
        removed.remove(productId) { dao.deleteProduct(productId) }
        deleteInBackground(mid) {
            remote.deleteProduct(mid, productId)
        }
    }

    override suspend fun saveUnit(unit: ProductUnit) {
        val mid = merchantId()
        val toSave = unit.copy(
            id = unit.id.ifEmpty {
                UUID.randomUUID().toString()
            },
            updatedAt = System.currentTimeMillis(),
            syncStatus = SyncStatus.PENDING
        )
        dao.insertUnit(toSave.toEntity())
        syncInBackground(mid) {
            sendUnit(mid, toSave.id)
        }
    }

    override suspend fun updateUnit(unit: ProductUnit) {
        val mid = merchantId()
        val updated = unit.copy(updatedAt = System.currentTimeMillis(), syncStatus = SyncStatus.PENDING)
        dao.updateUnit(updated.toEntity())
        syncInBackground(mid) {
            sendUnit(mid, updated.id)
        }
    }

    override suspend fun deleteUnit(unitId: String) {
        val mid = merchantId()
        val productId = dao.getProductIdForUnit(unitId) ?: run {
            dao.deleteUnit(unitId)
            return
        }
        dao.deleteUnit(unitId)
        deleteInBackground(mid) {
            remote.deleteUnit(mid, unitId, productId)
        }
    }

    override suspend fun syncPendingProducts() {
        val mid = merchantId()
        if (mid.isEmpty()) return
        if (useOutboxFence && corrections == null && database.saleOutboxDao().hasOutstandingFor(mid)) return

        dao.getPendingProducts().forEach {
            try { sendProduct(mid, it.id) } catch (_: Exception) {}
        }
        if (corrections != null) return
        dao.getPendingUnits().forEach {
            try { sendUnit(mid, it.id) } catch (_: Exception) {}
        }
    }

    private suspend fun sendProduct(merchant: String, id: String) = send(merchant) {
        if (corrections != null) return@send sendProductWithUnits(merchant, id)
        val row = dao.getById(id)?.product ?: return@send
        remote.uploadProduct(merchant, row.toDomain().copy(syncStatus = SyncStatus.SYNCED))
        dao.finishProductUpload(row)
    }

    private suspend fun sendProductWithUnits(merchant: String, id: String) {
        val (row, waiting) = database.inTransaction { dao.getById(id) to waitingChanges.of(merchant) }
        if (row == null || row.product.syncStatus == SyncStatus.SYNCED.name) return
        // Whoever has a new unit first tells the server its stock without what is still queued.
        val stock = remote.uploadProductWithUnits(merchant, row.product.toDomain().copy(syncStatus = SyncStatus.SYNCED), row.units.map {
            it.toDomain().copy(quantityInStock = exactSum(it.quantityInStock, -(waiting.stock[it.id] ?: 0.0)), syncStatus = SyncStatus.SYNCED)
        })
        database.inTransaction {
            dao.finishProductUpload(row.product)
            val left = waitingChanges.of(merchant)
            if (left.isStill(waiting)) stock.forEach { (unit, quantity) -> database.receiveStock(unit, quantity, left) }
        }
    }

    private suspend fun sendUnit(merchant: String, id: String) = send(merchant) {
        val row = dao.getUnit(id) ?: return@send
        remote.uploadUnit(merchant, row.toDomain().copy(syncStatus = SyncStatus.SYNCED))
        dao.finishUnitUpload(row)
    }

    /**
     * What is not sent keeps waiting in its row, for [syncPendingProducts]. Without [corrections] the row brings the whole
     * stock, and has to wait for the queued sales.
     */
    private suspend fun send(merchant: String, row: suspend () -> Unit) = order.alone {
        if (!useOutboxFence || (merchantId() == merchant && (corrections != null || !database.saleOutboxDao().hasOutstandingFor(merchant)))) row()
    }

    private fun syncInBackground(merchant: String, block: suspend () -> Unit) {
        syncScope.launch {
            if (useOutboxFence && merchantId() != merchant) return@launch
            try {
                block()
            } catch (_: Exception) {}
        }
    }

    /** Nothing is left here that could be sent later, so it waits for the queued sales instead of giving up. */
    private fun deleteInBackground(merchant: String, block: suspend () -> Unit) {
        syncScope.launch {
            if (useOutboxFence) database.saleOutboxDao().observeOutstanding().first { it == 0 }
            if (merchantId() != merchant) return@launch
            try {
                block()
            } catch (_: Exception) {}
        }
    }

    private fun ProductWithUnitsRelation.toDomainWithUnits() = ProductWithUnits(
        product = product.toDomain(),
        units = units.map {
            it.toDomain()
        }
    )

    private companion object { const val RETRY_MILLIS = 30_000L }
}
