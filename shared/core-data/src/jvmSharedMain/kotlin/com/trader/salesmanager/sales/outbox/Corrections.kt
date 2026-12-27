package com.trader.salesmanager.sales.outbox

import java.util.concurrent.atomic.AtomicInteger
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.google.gson.Gson
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.isInTransaction
import com.trader.core.data.local.entity.CashBoxEntity
import com.trader.core.data.local.entity.CashBoxMovementEntity
import com.trader.core.data.local.entity.ProductUnitEntity
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.core.data.local.entity.StockMovementEntity
import com.trader.core.data.repository.CorrectionGroup
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Stock and money that change without a sale: a count, a corrected cash box, another quantity in the form of a product.
 * They go through the queue of the sales, as a difference. The number itself would undo what another device sold
 * since this one last heard of the server.
 */
class Corrections(private val db: AppDatabase, private val store: DataStore<Preferences>? = null) : CorrectionGroup {
    private class Group(val merchant: String) : AbstractCoroutineContextElement(Group) {
        val parts = mutableListOf<Part>()
        companion object Key : CoroutineContext.Key<Group>
    }
    private class Part(val change: RemoteChange, val movement: RemoteChange?, val local: SaleLocalState)

    override suspend fun <T> together(merchantId: String, correct: suspend () -> T): T {
        adoptEarlierOnes(merchantId)
        val group = Group(merchantId)
        return db.inTransaction {
            val result = withContext(group) { correct() }
            group.parts.chunked(MOST_PARTS).forEach { queue(merchantId, it) }
            result
        }
    }

    /** To be called in the transaction that changed the unit, with the row from before. */
    suspend fun stock(merchantId: String, before: ProductUnitEntity, movement: StockMovementEntity?) {
        val after = db.productDao().getUnit(before.id) ?: return
        if (after.quantityInStock == before.quantityInStock) return
        val unsent = db.productDao().getById(before.productId)?.product?.syncStatus != "SYNCED"
        val quantity = mapOf("quantityInStock" to after.quantityInStock)
        add(merchantId, Part(
            RemoteChange("FIRESTORE", unitPath(before.productId, before.id), mapOf("quantityInStock" to before.quantityInStock),
                if (unsent) after.toRow() else quantity, own = unsent),
            movement?.let { RemoteChange("FIRESTORE", "stock_movements/${it.id}", null, it.toRow()) },
            SaleLocalState(null, emptyList(), listOf(after), listOfNotNull(movement), emptyList(), emptyList())))
    }

    /** To be called in the transaction that changed the box, with the row from before. */
    suspend fun money(merchantId: String, before: CashBoxEntity, movementId: String) {
        val after = db.cashBoxDao().getById(before.id) ?: return
        val movement = db.cashBoxMovementDao().getById(movementId) ?: return
        add(merchantId, Part(
            RemoteChange("RTDB", "cash_boxes/${before.id}", before.toRow(), after.toRow()),
            RemoteChange("RTDB", "cash_box_movements/${movement.id}", null, movement.toRow()),
            SaleLocalState(null, emptyList(), emptyList(), emptyList(), listOf(after.copy(merchantId = merchantId)), listOf(movement.copy(merchantId = merchantId)))))
    }

    private suspend fun add(merchantId: String, part: Part) {
        val group = currentCoroutineContext()[Group]
        // A row can be in an event only once.
        if (group != null && group.merchant == merchantId && group.parts.none { it.change.path == part.change.path }) group.parts += part
        else queue(merchantId, listOf(part))
    }

    private suspend fun queue(merchantId: String, parts: List<Part>) {
        val local = SaleLocalState(null, emptyList(), parts.flatMap { it.local.units }, parts.flatMap { it.local.stock },
            parts.flatMap { it.local.boxes }, parts.flatMap { it.local.cash })
        val payload = SalePayload(ConditionalProtocol.SHARED, parts.flatMap { listOfNotNull(it.change, it.movement) }, local)
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        db.saleOutboxDao().insert(SaleOutboxEntity(eventId = id, operationId = "correction:$id", merchantId = merchantId,
            aggregateId = -Random.nextLong(1, 1L shl 53), aggregateRevision = 1, eventType = ConditionalProtocol.CORRECTION,
            payloadVersion = ConditionalProtocol.SHARED, payload = Gson().toJson(payload), createdAt = now, updatedAt = now))
    }

    /** Merchants without anything left by an earlier version, and how many backups had been restored then. */
    private val adopted = ConcurrentHashMap<String, Int>()

    /**
     * Earlier versions of the application sent the numbers themselves, and may have left some that never arrived. Once
     * for each account, these are queued as they are; after that every change without a sale is queued as a difference.
     * To be called before anything is changed. Doing it twice does no harm: what is queued is not queued again.
     */
    suspend fun adoptEarlierOnes(merchantId: String) {
        val backups = backups.get()
        if (merchantId.isBlank() || adopted[merchantId] == backups) return
        val done = booleanPreferencesKey("corrections_queued|$merchantId")
        val again = store?.data?.first()?.get(done) == true
        db.inTransaction {
            shareEarlierSales(merchantId)
            adopt(merchantId, again)
        }
        if (db.isInTransaction()) return // it can still be undone
        if (!again) store?.edit { it[done] = true }
        adopted[merchantId] = backups
    }

    /** An earlier version compared the stock with the server, and stopped for good when another device had sold something. */
    suspend fun shareEarlierSales(merchantId: String) = db.inTransaction {
        db.saleOutboxDao().queuedBefore(merchantId, ConditionalProtocol.SHARED).forEach { event ->
            val payload = runCatching { ConditionalProtocol.parse(event.payload) }.getOrNull() ?: return@forEach
            db.saleOutboxDao().revive(event.eventId, ConditionalProtocol.SHARED, Gson().toJson(
                payload.copy(version = ConditionalProtocol.SHARED, changes = payload.changes.map { it.copy(replaces = it.own) })))
        }
    }

    /** [again]: only what a restored backup brought. A price that waits with its product is no leftover then. */
    private suspend fun adopt(merchantId: String, again: Boolean) {
        val queue = db.saleOutboxDao()
        val queued = HashSet<String>()
        queue.queued(merchantId).forEach { event -> queue.get(event.eventId)?.let { row ->
            runCatching { ConditionalProtocol.parse(row.payload).changes }.getOrNull()?.forEach { queued += it.path }
        } }
        // The movements of a sale in the queue belong to the queue, sent or not.
        suspend fun left(sale: Long?, path: String) = path !in queued && (sale == null || !queue.manages(sale))
        val movements = db.stockMovementDao().getPending().filter { it.merchantId == merchantId && left(it.relatedTransactionId, "stock_movements/${it.id}") }
        val units = db.productDao().getPendingUnits().filter { unit ->
            val product = db.productDao().getById(unit.productId)?.product
            unitPath(unit.productId, unit.id) !in queued && product?.merchantId == merchantId && (!again || product.syncStatus == "SYNCED") }
        val cash = db.cashBoxMovementDao().getPending().filter { it.merchantId == merchantId && left(it.relatedTransactionId, "cash_box_movements/${it.id}") }
        val boxes = if (again) emptyList() else db.cashBoxDao().getPending().filter { it.merchantId == merchantId && "cash_boxes/${it.id}" !in queued &&
            (it.currentBalance != 0.0 || it.initialBalanceSetAt != null) }
        val parts = units.map { Part(RemoteChange("FIRESTORE", unitPath(it.productId, it.id), null, it.toRow(), own = true, replaces = true), null,
                SaleLocalState(null, emptyList(), listOf(it), emptyList(), emptyList(), emptyList())) } +
            movements.map { Part(RemoteChange("FIRESTORE", "stock_movements/${it.id}", null, it.toRow()), null,
                SaleLocalState(null, emptyList(), emptyList(), listOf(it), emptyList(), emptyList())) } +
            boxes.map { Part(RemoteChange("RTDB", "cash_boxes/${it.id}", null, it.toRow(), own = true, replaces = true), null,
                SaleLocalState(null, emptyList(), emptyList(), emptyList(), listOf(it), emptyList())) } +
            cash.map { Part(RemoteChange("RTDB", "cash_box_movements/${it.id}", null, it.toRow()), null,
                SaleLocalState(null, emptyList(), emptyList(), emptyList(), emptyList(), listOf(it))) }
        parts.chunked(MOST_PARTS).forEach { queue(merchantId, it) }
        // A new price may wait in the row of the unit, and it is sent with the product.
        units.map { it.productId }.distinct().forEach { db.productDao().markProductPending(it) }
    }

    companion object {
        private const val MOST_PARTS = 150
        private val backups = AtomicInteger()

        /** A backup can bring what an earlier version of the application had left. */
        fun restored() { backups.incrementAndGet() }
    }
}
