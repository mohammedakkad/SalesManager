package com.trader.salesmanager.sales.outbox

import com.trader.core.data.local.db.AppDatabase
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.ConcurrentHashMap

/**
 * What the queued events of a merchant will still change on the server. Other devices change the same stock and the same
 * boxes, so what this device shows is always: what the server has, and these differences.
 */
class Waiting internal constructor(
    /** Difference of each unit, by its id. */
    val stock: Map<String, Double>,
    /** Difference of each cash box, by its id. */
    val money: Map<String, Double>,
    /** Sales with a queued event. */
    val sales: Set<Long>,
    private val unsure: Set<String>,
    private val attempts: Map<String, Int> = emptyMap(),
) {
    /** Nothing that waited [earlier] was sent since then. What the server answered in between has none of it. */
    fun isStill(earlier: Waiting) = earlier.attempts.all { (event, count) -> attempts[event] == count }

    /** An event with this row was sent without an answer: nobody knows whether the server has its difference already. */
    fun isUnsure(path: String) = path in unsure
}

class WaitingChanges(private val db: AppDatabase) {
    private class Effect(val stock: Map<String, Double>, val money: Map<String, Double>, val replaced: Set<String>, val paths: Set<String>)
    private val effects = ConcurrentHashMap<String, Effect>()

    /** To be read in the transaction that writes what came from the server. */
    suspend fun of(merchant: String): Waiting {
        val queued = db.saleOutboxDao().queued(merchant)
        effects.keys.retainAll(queued.mapTo(HashSet()) { it.eventId })
        val stock = HashMap<String, Double>()
        val money = HashMap<String, Double>()
        val unsure = HashSet<String>()
        queued.forEach { event ->
            val effect = effects[event.eventId] ?: effect(event.eventId)?.also { effects[event.eventId] = it } ?: return@forEach
            effect.stock.forEach { (id, change) -> stock[id] = exactSum(stock[id] ?: 0.0, change) }
            effect.money.forEach { (id, change) -> money[id] = exactSum(money[id] ?: 0.0, change) }
            unsure += effect.replaced
            // Restored from a backup or tried before: it may have arrived.
            if (event.retryCount > 0 || event.lastError != null) unsure += effect.paths
        }
        return Waiting(stock, money, queued.mapTo(HashSet()) { it.aggregateId }, unsure, queued.associate { it.eventId to it.retryCount })
    }

    private suspend fun effect(eventId: String): Effect? {
        val changes = db.saleOutboxDao().get(eventId)?.let { runCatching { ConditionalProtocol.parse(it.payload).changes }.getOrNull() } ?: return null
        val stock = HashMap<String, Double>()
        val money = HashMap<String, Double>()
        changes.forEach { change ->
            change.unitId()?.let { id -> stock[id] = change.difference("quantityInStock") }
            change.boxId()?.let { id -> money[id] = change.difference("currentBalance") }
        }
        val rows = changes.filter { it.unitId() != null || it.boxId() != null }
        return Effect(stock, money, rows.filter { it.replaces }.mapTo(HashSet()) { it.path }, rows.mapTo(HashSet()) { it.path })
    }
}

fun RemoteChange.unitId(): String? = path.split('/').takeIf { backend == "FIRESTORE" && it.size == 4 && it[0] == "products" }?.get(3)
fun RemoteChange.boxId(): String? = path.split('/').takeIf { backend == "RTDB" && it[0] == "cash_boxes" }?.get(1)
fun unitPath(productId: String, unitId: String) = "products/$productId/units/$unitId"

/** By how much this event changes [field]. */
fun RemoteChange.difference(field: String): Double {
    fun number(row: Map<String, Any?>?) = (row?.get(field) as? Number)?.toDouble() ?: 0.0
    return exactSum(number(after), -number(before))
}

/**
 * The sum without the error of binary fractions: 0.3 - 0.1 is 0.2 and not 0.19999999999999998. Two devices that add the
 * same differences in another order must arrive at the same number. Any other digits stay as they are.
 */
fun exactSum(left: Double, right: Double): Double {
    val sum = left + right
    if (!sum.isFinite()) return sum
    val rounded = BigDecimal(sum).setScale(9, RoundingMode.HALF_EVEN).toDouble()
    val error = 4 * Math.ulp(maxOf(kotlin.math.abs(left), kotlin.math.abs(right)))
    return if (kotlin.math.abs(rounded - sum) <= error) rounded + 0.0 else sum
}

/** The server has [quantity] of the unit now. With what is still queued here, that is the stock of the shop. */
suspend fun AppDatabase.receiveStock(unitId: String, quantity: Double, waiting: Waiting) {
    val unit = productDao().getUnit(unitId) ?: return
    if (waiting.isUnsure(unitPath(unit.productId, unitId))) return
    // A price of this device waits together with its product.
    val sent = unitId !in waiting.stock && productDao().getById(unit.productId)?.product?.syncStatus == "SYNCED"
    productDao().receiveQuantity(unitId, exactSum(quantity, waiting.stock[unitId] ?: 0.0), if (sent) "SYNCED" else "PENDING")
}
