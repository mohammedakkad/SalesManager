package com.trader.salesmanager.sales.outbox

import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.entity.*

/** Stable legacy projection shapes. Only changed rows are retained in the immutable event. */
internal class SaleProjection private constructor(private val values: Map<Pair<String,String>,Map<String,Any?>>, val local: SaleLocalState) {
    fun changesTo(after: SaleProjection): List<RemoteChange> = (values.keys + after.values.keys).sortedWith(compareBy({it.first},{it.second}))
        .mapNotNull { key -> if (values[key] == after.values[key]) null else RemoteChange(key.first,key.second,values[key],after.values[key]) }

    /** Rows that wait for their upload, by the path of [RemoteChange]. */
    private val waiting = (local.units.filter { it.syncStatus!="SYNCED" }.map { "products/${it.productId}/units/${it.id}" } +
        local.boxes.filter { it.syncStatus!="SYNCED" }.map { "cash_boxes/${it.id}" } +
        listOfNotNull(local.transaction).filter { it.syncStatus!="SYNCED" }.map { "transactions/${it.id}" } +
        local.invoices.filter { it.syncStatus!="SYNCED" }.map { "invoice_items/${it.id}" } +
        local.returns.filter { it.syncStatus!="SYNCED" }.map { "return_invoices/${it.id}" }).toSet()

    /** [changesTo], with the rows marked that wait for more than the events queued before this one. */
    suspend fun changesTo(after: SaleProjection, db: AppDatabase, merchant: String): List<RemoteChange> {
        // Once the queue is empty, the rows of its events are marked as sent: what still waits was changed elsewhere.
        val queue=db.saleOutboxDao().hasOutstandingFor(merchant)
        return changesTo(after).map { change ->
            if (change.before==null || change.path !in waiting) return@map change
            val payload=if (queue) db.saleOutboxDao().latestPayloadWith(merchant,"\"path\":\"${change.path}\"")?.let(ConditionalProtocol::parse) else null
            val queued=payload?.changes.orEmpty().firstOrNull { it.path==change.path && it.backend==change.backend }?.after
            val own=!ConditionalProtocol.matches(queued,change.before)
            val unit=local.units.firstOrNull { change.path=="products/${it.productId}/units/${it.id}" } ?: return@map change.copy(own=own)
            // A new price waits behind the queue as well, and the event marks the whole row as sent.
            val changed=own || payload?.local?.units.orEmpty().none { it.id==unit.id && it.toRow()-MOVING==unit.toRow()-MOVING }
            if (changed) change.copy(own=own, after=after.local.units.firstOrNull { it.id==unit.id }?.toRow() ?: change.after) else change
        }
    }
    companion object {
        /** What a sale itself changes in a unit. */
        private val MOVING = setOf("quantityInStock", "updatedAt")

        suspend fun capture(db: AppDatabase, merchant: String, id: Long,
            unitRefs: Set<Pair<String,String>>, cashMethods: Set<Long>): SaleProjection {
            val units=unitRefs.groupBy { it.first }.flatMap { (product, keys) -> db.productDao().getUnitsForProduct(product).filter { unit -> keys.any { it.second==unit.id } } }
            val local=SaleLocalState(db.transactionDao().getTransactionById(id),db.invoiceItemDao().getForTransactionOnce(id),units,
                db.stockMovementDao().forTransactionOnce(id).filter { it.merchantId==merchant },cashMethods.mapNotNull { db.cashBoxDao().getByPaymentMethodId(it) }.filter { it.merchantId==merchant },
                db.cashBoxMovementDao().forTransactionOnce(id).filter { it.merchantId==merchant }, db.returnDao().forTransactionOnce(id).filter { it.merchantId==merchant })
            val values = linkedMapOf<Pair<String,String>,Map<String,Any?>>()
            fun add(backend:String,path:String,value:Map<String,Any?>) { values[backend to path]=value }
            listOfNotNull(local.transaction).forEach { t -> add("RTDB","transactions/${t.id}",mapOf(
                "id" to t.id,"customerId" to t.customerId,"amount" to t.amount,"originalAmount" to (t.originalAmount ?: t.amount),
                "returnStatus" to (t.returnStatus ?: "NONE"),"isPaid" to t.isPaid,"paymentType" to t.paymentType,"paymentMethodId" to t.paymentMethodId,
                "note" to t.note,"date" to t.date,"paidAt" to t.paidAt,"hasItems" to t.hasItems,"dueDate" to t.dueDate,"reminderEnabled" to t.reminderEnabled)) }
            local.invoices.filter { it.merchantId==merchant }.forEach { i ->
                val map=mapOf("id" to i.id,"transactionId" to i.transactionId,"productId" to i.productId,"productName" to i.productName,
                    "unitId" to i.unitId,"unitLabel" to i.unitLabel,"quantity" to i.quantity,"pricePerUnit" to i.pricePerUnit,"totalPrice" to i.totalPrice)
                add("RTDB","invoice_items/${i.id}",map);add("FIRESTORE","invoice_items/${i.id}",map + ("merchantId" to merchant))
            }
            units.forEach { unit -> add("FIRESTORE","products/${unit.productId}/units/${unit.id}",mapOf("quantityInStock" to unit.quantityInStock)) }
            local.stock.filter { it.merchantId==merchant }.forEach { m -> add("FIRESTORE","stock_movements/${m.id}",m.toRow()) }
            local.boxes.filter { it.merchantId==merchant }.forEach { b -> add("RTDB","cash_boxes/${b.id}",b.toRow()) }
            local.cash.filter { it.merchantId==merchant }.forEach { m -> add("RTDB","cash_box_movements/${m.id}",m.toRow()) }
            local.returns.filter { it.merchantId==merchant }.forEach { r ->
                val items=db.returnDao().getReturnItems(r.id).associate { i -> i.id to mapOf("id" to i.id,"productId" to i.productId,"productName" to i.productName,
                    "unitId" to i.unitId,"unitLabel" to i.unitLabel,"originalQuantity" to i.originalQuantity,"returnedQty" to i.returnedQuantity,
                    "pricePerUnit" to i.pricePerUnit,"costPricePerUnit" to i.costPricePerUnit,"totalRefund" to i.totalRefund,"lostProfit" to i.lostProfit) }
                add("RTDB","return_invoices/${r.id}",mapOf("id" to r.id,"originalTransactionId" to r.originalTransactionId,"returnType" to r.returnType,
                    "totalRefund" to r.totalRefund,"note" to r.note,"createdAt" to r.createdAt,"merchantId" to merchant,"items" to items))
            }
            return SaleProjection(values, local)
        }
    }
}

// The shape of each row on the server.

/** As ProductFirestoreService writes it, for a unit that the server may not have at all. */
internal fun ProductUnitEntity.toRow(): Map<String,Any?> = mapOf("id" to id,"productId" to productId,"unitType" to unitType,"unitLabel" to unitLabel,
    "price" to price,"costPrice" to costPrice,"quantityInStock" to quantityInStock,"itemsPerCarton" to itemsPerCarton,
    "lowStockThreshold" to lowStockThreshold,"isDefault" to isDefault,"weightUnit" to weightUnit,"createdAt" to createdAt,"updatedAt" to updatedAt,"syncStatus" to "SYNCED")
internal fun StockMovementEntity.toRow(): Map<String,Any?> = mapOf(
    "id" to id,"productId" to productId,"productName" to productName,"unitId" to unitId,"unitLabel" to unitLabel,
    "movementType" to movementType,"quantity" to quantity,"quantityBefore" to quantityBefore,"quantityAfter" to quantityAfter,
    "relatedTransactionId" to relatedTransactionId,"note" to note,"merchantId" to merchantId,"createdAt" to createdAt)
internal fun CashBoxEntity.toRow(): Map<String,Any?> = mapOf(
    "id" to id,"paymentMethodId" to paymentMethodId,"paymentMethodName" to paymentMethodName,"currentBalance" to currentBalance,
    "initialBalance" to initialBalance,"initialBalanceSetAt" to initialBalanceSetAt,"updatedAt" to updatedAt)
internal fun CashBoxMovementEntity.toRow(): Map<String,Any?> = mapOf(
    "id" to id,"cashBoxId" to cashBoxId,"paymentMethodName" to paymentMethodName,"type" to type,
    "amountDelta" to amountDelta,"balanceAfter" to balanceAfter,"note" to note,"relatedTransactionId" to relatedTransactionId,"createdAt" to createdAt)
