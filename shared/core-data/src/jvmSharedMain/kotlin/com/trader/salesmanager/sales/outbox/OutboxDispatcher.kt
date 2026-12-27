package com.trader.salesmanager.sales.outbox

import com.trader.salesmanager.sales.SaleNumbers
import com.google.gson.Gson
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.core.sync.SendingOrder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.UUID

/** AGAIN: the event was not sent, but nothing keeps it from being sent now. */
enum class DispatchResult { IDLE, ACKNOWLEDGED, RETRY, CONFLICT, PAUSED, STALE, AGAIN }
/** DONE: nothing left that a later attempt could send. RETRY: call again after a delay. */
enum class DrainResult { DONE, RETRY }

class OutboxDispatcher(
    private val db: AppDatabase,
    private val transport: OutboxTransport,
    private val sessions: Flow<String>,
    private val currentMerchant: suspend () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val leaseMillis: Long = 60000,
    private val timeoutMillis: Long = 20000,
    private val order: SendingOrder = SendingOrder(),
    private val numbers: SaleNumbers? = null,
    private val corrections: Corrections? = null,
    /** After a failure an event waits longer every time, but not longer than this. */
    private val longestPauseMillis: Long = 6*60*60*1000L
) {
    private val waiting=WaitingChanges(db)
    /** By merchant: the last event of the queue whose rows are all marked as sent. */
    private val marked=java.util.concurrent.ConcurrentHashMap<String,Long>()

    suspend fun once(merchant: String): DispatchResult = order.alone { sendFirst(merchant) }

    private suspend fun sendFirst(merchant: String): DispatchResult {
        if (merchant.isBlank() || currentMerchant()!=merchant) return DispatchResult.PAUSED
        corrections?.adoptEarlierOnes(merchant)
        val token=UUID.randomUUID().toString()
        val event=db.saleOutboxDao().claim(merchant,token,clock(),leaseMillis)
        if(event==null) {
            if(currentMerchant()!=merchant) return DispatchResult.PAUSED
            // Recover status rows left by an older worker, even when no new sale is submitted.
            val last=db.inTransaction {
                val last=if(!db.saleOutboxDao().hasOutstandingFor(merchant)) acknowledgeDrainedQueue(merchant) else null
                currentCoroutineContext().ensureActive()
                last
            }
            if(last!=null) marked[merchant]=last
            return DispatchResult.IDLE
        }
        try {
            if (currentMerchant()!=merchant) throw SessionChanged()
            // Every product of a long invoice is read on its own, and a slow connection needs its time for each.
            val time=timeoutMillis+(event.payload.length/BYTES_A_SECOND)*1000L
            if(time>timeoutMillis) db.saleOutboxDao().extendLease(event.eventId,token,clock()+leaseMillis+time)
            val result=coroutineScope {
                val send=async { withTimeout(time) { transport.deliver(event) } }
                val guard=launch { sessions.first { it!=merchant };send.cancel(SessionChanged()) }
                try { send.await() } finally { guard.cancelAndJoin() }
            }
            currentCoroutineContext().ensureActive()
            if (currentMerchant()!=merchant) throw SessionChanged()
            return when(result) {
                is RemoteDelivery.Conflict -> if(event.payloadVersion!=ConditionalProtocol.SHARED && corrections!=null) db.inTransaction {
                    if(db.saleOutboxDao().finishAttempt(event.eventId,event.aggregateRevision,token,"CONFLICTING",0,clock(),result.reason.take(160))!=1) return@inTransaction DispatchResult.STALE
                    corrections.shareEarlierSales(merchant)
                    DispatchResult.AGAIN
                } else {
                    val changed=db.saleOutboxDao().finishAttempt(event.eventId,event.aggregateRevision,token,"CONFLICTING",0,clock(),result.reason.take(160))
                    if(changed==1) DispatchResult.CONFLICT else DispatchResult.STALE
                }
                is RemoteDelivery.Applied -> finish(event,token,result.receipt) { settle(event,result) }
                is RemoteDelivery.Superseded -> finish(event,token,SUPERSEDED) { giveUp(event,result.reason) }.also { order.tookBack() }
                RemoteDelivery.NumberTaken -> if(numbers==null) {
                    db.saleOutboxDao().finishAttempt(event.eventId,event.aggregateRevision,token,"CONFLICTING",0,clock(),"NUMBER_TAKEN")
                    DispatchResult.CONFLICT
                } else db.inTransaction {
                    if(db.saleOutboxDao().finishAttempt(event.eventId,event.aggregateRevision,token,"PENDING",0,clock(),"")!=1) return@inTransaction DispatchResult.STALE
                    renumber(event)
                    currentCoroutineContext().ensureActive()
                    DispatchResult.AGAIN
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            retry(event,token,"TIMEOUT_UNCERTAIN")
            return DispatchResult.RETRY
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { retry(event,token,"CANCELLED_UNCERTAIN") }
            if(cancelled is SessionChanged || currentMerchant()!=merchant) return DispatchResult.PAUSED
            throw cancelled
        } catch (error: Exception) {
            retry(event,token,error.javaClass.simpleName)
            return DispatchResult.RETRY
        }
    }
    /** Sends the merchant's queue in order. Shared by the Android worker and the desktop job. */
    suspend fun drain(merchant: String): DrainResult {
        while (true) {
            currentCoroutineContext().ensureActive()
            when (once(merchant)) {
                DispatchResult.ACKNOWLEDGED, DispatchResult.AGAIN -> Unit
                DispatchResult.RETRY, DispatchResult.STALE -> return DrainResult.RETRY
                DispatchResult.PAUSED, DispatchResult.CONFLICT -> return DrainResult.DONE
                DispatchResult.IDLE -> {
                    val first = db.saleOutboxDao().firstUnacknowledged(merchant)
                    return if (first != null && first.state != "CONFLICTING") DrainResult.RETRY else DrainResult.DONE
                }
            }
        }
    }
    /** As [drain], without the pause after a failure: the connection is back, or the merchant asks for it. */
    suspend fun hurry(merchant: String): DrainResult {
        db.inTransaction {
            corrections?.shareEarlierSales(merchant)
            db.saleOutboxDao().firstUnacknowledged(merchant)?.takeIf { it.state=="CONFLICTING" }?.let {
                db.saleOutboxDao().revive(it.eventId,it.payloadVersion,it.payload)
            }
            db.saleOutboxDao().hurry(merchant)
        }
        return drain(merchant)
    }
    private suspend fun finish(event:SaleOutboxEntity,token:String,receipt:String,rows:suspend ()->Unit):DispatchResult {
        var last:Long?=null
        val result=db.inTransaction {
            val changed=db.saleOutboxDao().acknowledge(event.eventId,event.aggregateRevision,token,clock(),receipt.take(200))
            if(changed==1) {
                if(event.payloadVersion==ConditionalProtocol.SHARED) rows()
                // After a backup was restored, events from long ago are sent once more.
                if(event.sequence<=(marked[event.merchantId] ?: 0)) marked.remove(event.merchantId)
                if(!db.saleOutboxDao().hasOutstandingFor(event.merchantId)) last=acknowledgeDrainedQueue(event.merchantId)
            }
            currentCoroutineContext().ensureActive()
            if(changed==1) DispatchResult.ACKNOWLEDGED else DispatchResult.STALE
        }
        last?.let { marked[event.merchantId]=it }
        return result
    }

    /** The server has the event. Its rows do not wait any more, whatever else is queued. */
    private suspend fun settle(event:SaleOutboxEntity,result:RemoteDelivery.Applied) {
        val stock=result.stock ?: return
        val left=waiting.of(event.merchantId)
        stock.forEach { (unit,quantity) -> db.receiveStock(unit,quantity,left) }
        result.products.forEach { db.productDao().countOwnChange(it) }
        val payload=ConditionalProtocol.parse(event.payload)
        // Another device removed the unit from the catalog: there is nothing to wait for.
        payload.changes.mapNotNull { it.unitId() }.filter { it !in stock && it !in left.stock }.forEach { db.productDao().markUnitSynced(it) }
        if(event.aggregateId !in left.sales) acknowledgeSale(event,payload.local)
    }

    /**
     * Another device changed the sale first, and the server never took this event. What it did to the stock and the money
     * on this device is taken back. The sale itself arrives as the other device left it: nothing waits in its rows any more.
     */
    private suspend fun giveUp(event:SaleOutboxEntity,reason:String) {
        if(reason.isNotBlank()) db.saleOutboxDao().markSuperseded(event.eventId,"SUPERSEDED:$reason".take(160))
        val left=waiting.of(event.merchantId)
        val now=clock()
        ConditionalProtocol.parse(event.payload).changes.forEach { change ->
            val id=change.path.substringAfterLast('/')
            when(change.path.substringBefore('/')) {
                "products" -> db.productDao().getUnit(id)?.let { unit ->
                    val sent=id !in left.stock && db.productDao().getById(unit.productId)?.product?.syncStatus=="SYNCED"
                    db.productDao().receiveQuantity(id,exactSum(unit.quantityInStock,-change.difference("quantityInStock")),if(sent) "SYNCED" else "PENDING")
                }
                "cash_boxes" -> db.cashBoxDao().getById(id)?.let { box ->
                    db.cashBoxDao().updateBalance(id,exactSum(box.currentBalance,-change.difference("currentBalance")),now)
                    if(id !in left.money) db.cashBoxDao().markSynced(id)
                }
                "stock_movements" -> if(change.before==null) db.stockMovementDao().deleteById(id)
                "cash_box_movements" -> if(change.before==null) db.cashBoxMovementDao().deleteById(id)
                "return_invoices" -> if(change.before==null) db.returnDao().deleteById(id)
                "invoice_items" -> if(change.before==null) db.invoiceItemDao().deleteById(id)
            }
        }
        if(event.aggregateId in left.sales) return
        // Also what an earlier event wrote: it was sent while this one was still queued.
        val sale=event.aggregateId
        db.transactionDao().markSynced(sale)
        db.invoiceItemDao().getForTransactionOnce(sale).forEach { db.invoiceItemDao().markSynced(it.id) }
        db.returnDao().forTransactionOnce(sale).forEach { db.returnDao().markSynced(it.id) }
        db.stockMovementDao().forTransactionOnce(sale).forEach { db.stockMovementDao().markSynced(it.id) }
        db.cashBoxMovementDao().forTransactionOnce(sale).forEach { db.cashBoxMovementDao().markSynced(it.id) }
    }

    /** Nothing of this sale was sent yet, so only this device has to know its new number. */
    private suspend fun renumber(event:SaleOutboxEntity) {
        val old=event.aggregateId
        val numbers=checkNotNull(numbers)
        if(numbers.isOwn(event.merchantId,old)) numbers.move(event.merchantId)
        val new=numbers.next(event.merchantId)
        db.transactionDao().renumber(old,new)
        db.invoiceItemDao().renumber(old,new)
        db.returnDao().renumber(old,new)
        db.stockMovementDao().renumber(old,new)
        db.cashBoxMovementDao().renumber(old,new)
        db.saleOperationDao().renumber(event.merchantId,old,new)
        db.saleOutboxDao().forAggregate(event.merchantId,old).forEach {
            db.saleOutboxDao().rewrite(it.eventId,new,Gson().toJson(ConditionalProtocol.parse(it.payload).renumbered(old,new)))
        }
    }
    private suspend fun retry(event:SaleOutboxEntity,token:String,error:String) {
        val delay=minOf(longestPauseMillis,1000L shl minOf(16,maxOf(0,event.retryCount-1)))
        db.saleOutboxDao().finishAttempt(event.eventId,event.aggregateRevision,token,"FAILED",clock()+delay,clock(),error)
    }
    /** Called inside the receipt transaction: failures roll back the receipt and every status update. Returns the last event. */
    private suspend fun acknowledgeDrainedQueue(merchant: String): Long {
        var after=marked[merchant] ?: 0L
        while(true) {
            currentCoroutineContext().ensureActive()
            val page=db.saleOutboxDao().latestAcknowledgedPage(merchant,after,64)
            if(page.isEmpty()) return after
            page.forEach { acknowledgeMatchingRows(it) }
            after=page.last().sequence
        }
    }
    private suspend fun acknowledgeMatchingRows(event:SaleOutboxEntity) {
        val payload=Gson().fromJson(event.payload,SalePayload::class.java)
        val local=payload.local
        // The event also names stock and boxes that it did not change; a new price or a corrected balance in them was not sent.
        val sent=payload.changes.orEmpty().mapTo(mutableSetOf()) { it.path }
        acknowledgeSale(event,local)
        local.units.filter { "products/${it.productId}/units/${it.id}" in sent }.forEach { expected ->
            val current=db.productDao().getUnitsForProduct(expected.productId).find { it.id==expected.id }
            if(current!=null && current.syncStatus!="SYNCED" && db.productDao().getById(expected.productId)?.product?.merchantId==event.merchantId && current.copy(syncStatus="PENDING")==expected.copy(syncStatus="PENDING")) db.productDao().markUnitSynced(expected.id)
        }
        local.boxes.filter { "cash_boxes/${it.id}" in sent }.forEach { expected ->
            val current=db.cashBoxDao().getById(expected.id)
            if(current!=null && current.syncStatus!="SYNCED" && current.copy(syncStatus="PENDING")==expected.copy(syncStatus="PENDING")) db.cashBoxDao().markSynced(expected.id)
        }
    }
    /** What belongs to this sale or correction alone: the sale, its lines, returns and movements. */
    private suspend fun acknowledgeSale(event:SaleOutboxEntity,local:SaleLocalState) {
        local.transaction?.let { expected ->
            val current=db.transactionDao().getTransactionById(expected.id)
            if(current!=null && current.syncStatus!="SYNCED" && current.copy(syncStatus="PENDING")==expected.copy(syncStatus="PENDING") &&
                db.saleOperationDao().forTransaction(expected.id).all { it.merchantId==event.merchantId }) db.transactionDao().markSynced(expected.id)
        }
        local.invoices.forEach { expected ->
            val current=db.invoiceItemDao().getById(expected.id)
            if(current!=null && current.syncStatus!="SYNCED" && current.copy(syncStatus="PENDING")==expected.copy(syncStatus="PENDING")) db.invoiceItemDao().markSynced(expected.id)
        }
        // A correction has no sale to look for, and nobody changes the row of a movement.
        if(event.eventType==ConditionalProtocol.CORRECTION) {
            local.stock.forEach { db.stockMovementDao().markSynced(it.id) }
            local.cash.forEach { db.cashBoxMovementDao().markSynced(it.id) }
            return
        }
        val stock=db.stockMovementDao().forTransactionOnce(event.aggregateId).associateBy { it.id }
        local.stock.forEach { expected ->
            val current=stock[expected.id]
            if(current!=null && current.syncStatus!="SYNCED" && current.copy(syncStatus="PENDING")==expected.copy(syncStatus="PENDING")) db.stockMovementDao().markSynced(expected.id)
        }
        local.returns.orEmpty().forEach { expected ->
            val current=db.returnDao().getById(expected.id)
            if(current!=null && current.syncStatus!="SYNCED" && current.copy(syncStatus="PENDING")==expected.copy(syncStatus="PENDING")) db.returnDao().markSynced(expected.id)
        }
        local.cash.forEach { expected ->
            val current=db.cashBoxMovementDao().getById(expected.id)
            if(current!=null && current.syncStatus!="SYNCED" && current.copy(syncStatus="PENDING")==expected.copy(syncStatus="PENDING")) db.cashBoxMovementDao().markSynced(expected.id)
        }
    }

    companion object {
        /** The receipt of an event that the server refused, because another device came first. */
        const val SUPERSEDED="superseded"
        private const val BYTES_A_SECOND=2000
    }
    private class SessionChanged: CancellationException("Merchant session changed")
}
