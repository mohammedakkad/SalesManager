package com.trader.salesmanager.sales.outbox

import com.google.gson.Gson
import com.trader.core.data.local.entity.SaleOutboxEntity
import java.security.MessageDigest

/** Evaluated inside EACH backend's server-retried transaction. No blind monetary/quantity overwrite. */
object ConditionalProtocol {
    /** The version of an event for a shop with several devices, see [SalePayload]. */
    const val SHARED=2
    /** The type of an event without a sale: counted stock, a corrected cash box. Its aggregateId is a negative number of its own. */
    const val CORRECTION="ADJUST"
    enum class Decision { APPLY, DUPLICATE, CONFLICT }
    fun digest(event:SaleOutboxEntity):String=MessageDigest.getInstance("SHA-256").digest(event.payload.toByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    fun receipt(event:SaleOutboxEntity)=mapOf("eventId" to event.eventId,"revision" to event.aggregateRevision,"digest" to digest(event))
    fun decide(event:SaleOutboxEntity,receipt:Map<String,Any?>?,revision:Long,changes:List<RemoteChange>,current:Map<String,Map<String,Any?>?>):Decision {
        if(receipt!=null) return if(revision==event.aggregateRevision && matches(receipt,receipt(event))) Decision.DUPLICATE else Decision.CONFLICT
        if(revision!=event.aggregateRevision-1) return Decision.CONFLICT
        if(changes.any { !it.own && !matches(current[it.path],it.before) && !isThere(it,current[it.path]) }) return Decision.CONFLICT
        return Decision.APPLY
    }
    /** The very row this event would add: an earlier version sent some of them outside the queue as well. */
    private fun isThere(change:RemoteChange,current:Map<String,Any?>?)=change.before==null && change.after!=null && matches(current,change.after)
    fun matches(actual:Any?,expected:Any?):Boolean = when {
        expected==null -> actual==null
        expected is Number && actual is Number -> runCatching { java.math.BigDecimal(actual.toString()).compareTo(java.math.BigDecimal(expected.toString()))==0 }.getOrDefault(false)
        expected is Map<*,*> && actual is Map<*,*> -> expected.all { (key,value)-> matches(actual[key],value) }
        else -> actual==expected
    }
    /** Whole numbers stay whole, as they were written. */
    private val reader=com.google.gson.GsonBuilder().setObjectToNumberStrategy(com.google.gson.ToNumberPolicy.LONG_OR_DOUBLE).create()
    fun parse(payload:String):SalePayload=reader.fromJson(payload,SalePayload::class.java)
    fun payload(event:SaleOutboxEntity):SalePayload {
        val shared=event.payloadVersion==SHARED
        require((event.payloadVersion==1 || shared) && event.eventId.matches(Regex("[A-Za-z0-9_-]+")) && event.merchantId.matches(Regex("[A-Za-z0-9_-]+")) &&
            (event.aggregateId>0 || (shared && event.eventType==CORRECTION && event.aggregateId<0)) && event.aggregateRevision>0)
        val payload=parse(event.payload)
        requireNotNull(payload.local)
        requireNotNull(payload.changes)
        require(payload.version==event.payloadVersion && payload.changes.size<=2000)
        // One transaction holds 500 writes. Only the stock itself has to be in it, what lists a shared event may follow.
        if(shared) require(payload.changes.count { it.unitId()!=null }<=400 && event.payload.length<=2_000_000)
        else require(payload.changes.count { it.backend=="FIRESTORE" }<=450 && event.payload.toByteArray().size<=524288)
        require(payload.local.invoices.all { it.merchantId==event.merchantId } && payload.local.stock.all { it.merchantId==event.merchantId }
            && payload.local.boxes.all { it.merchantId==event.merchantId } && payload.local.cash.all { it.merchantId==event.merchantId }
            && payload.local.returns.orEmpty().all { it.merchantId==event.merchantId })
        payload.changes.forEach { change ->
            listOfNotNull(change.before,change.after).forEach { fields ->
                require(fields["merchantId"]==null || fields["merchantId"]==event.merchantId)
            }
            val parts=change.path.split('/')
            require(parts.all { it.matches(Regex("[A-Za-z0-9_-]+")) })
            require(when(change.backend) {
                "RTDB" -> parts.size==2 && parts[0] in setOf("transactions","invoice_items","cash_boxes","cash_box_movements","return_invoices")
                "FIRESTORE" -> (parts.size==2 && parts[0] in setOf("invoice_items","stock_movements")) || (parts.size==4 && parts[0]=="products" && parts[2]=="units")
                else -> false
            })
        }
        require(payload.changes.map { it.backend to it.path }.distinct().size==payload.changes.size)
        return payload
    }
}
