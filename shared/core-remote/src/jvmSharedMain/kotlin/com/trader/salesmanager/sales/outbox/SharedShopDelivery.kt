package com.trader.salesmanager.sales.outbox

import kotlin.math.abs
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.trader.core.data.local.entity.InvoiceItemEntity
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.core.data.remote.change
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

/**
 * Sends a queued event of a shop that several devices sell in at the same time.
 *
 * Stock and money are changed by the difference of the event, whatever another device did to them before. A sale is
 * changed only if it still is what this device showed when it changed it; otherwise the other device came first, and
 * this event is given up.
 *
 * There are two databases, and no transaction covers both. The transaction in Firestore decides: who writes the head of
 * a sale there may finish in the Realtime Database, and until its head stands there as well, the transaction refuses
 * everyone else. Every step can be repeated. The receipts tell which of them were done.
 */
internal class SharedShopDelivery(private val firestore: FirebaseFirestore, private val realtime: FirebaseDatabase, private val device: suspend () -> String) {

    suspend fun deliver(event: SaleOutboxEntity, payload: SalePayload): RemoteDelivery {
        // A request of an attempt that was given up can still reach the server later, and then finds its transaction closed.
        val open = AtomicBoolean(true)
        try {
            return Attempt(event, payload, open).deliver()
        } finally {
            open.set(false)
        }
    }

    private inner class Attempt(private val event: SaleOutboxEntity, private val payload: SalePayload, private val open: AtomicBoolean) {
        private val shop = realtime.getReference("merchants").child(event.merchantId)
        private val prefix = "merchants/${event.merchantId}"
        private val isSale = event.eventType != ConditionalProtocol.CORRECTION
        private val sale = shop.child("transactions/${event.aggregateId}")
        private val head = shop.child("_sale_heads/${event.aggregateId}")
        private val receipt = shop.child("_sale_events/${event.eventId}")
        private val inFirestore = payload.changes.filter { it.backend == "FIRESTORE" }
        private val inRealtime = payload.changes.filter { it.backend == "RTDB" }
        private val done get() = RemoteDelivery.Applied("${event.eventId}:${event.aggregateRevision}:${ConditionalProtocol.digest(event)}")

        /** The server never had this sale: an earlier version of the application kept it back, or lost it. */
        private var isMissing = false

        suspend fun deliver(): RemoteDelivery {
            // In this order: whoever stands in the head finished with the rows of the sale before it was written there.
            val (written, latest) = coroutineScope {
                val written = async { receipt.get().await().exists() }
                val latest = async { if (isSale) head.get().await().child("eventId").value as? String else null }
                written.await() to latest.await()
            }
            val objection = if (written || !isSale) null else objection(latest)
            val passed = try {
                if (isSale || inFirestore.isNotEmpty()) pass(latest, objection) else Passed()
            } catch (failure: Exception) {
                throw failure.refusal()?.let { return it.delivery } ?: failure
            }
            passed.lists.chunked(MOST_WRITES).forEach { part ->
                firestore.batch().apply { part.forEach { (row, content) -> if (content == null) delete(row) else set(row, content) } }.commit().await()
            }
            if (!written) try { rows() } catch (failure: Exception) { throw failure.refusal()?.let { return it.delivery } ?: failure }
            // Another device may have changed the sale since, but only after all of this one was there.
            if (isSale && passed.isLatest && latest != event.eventId) head.change { data ->
                if ((data.child("revision").value as? Number)?.toLong() ?: 0 < passed.revision) data.value = mapOf("revision" to passed.revision, "eventId" to event.eventId)
            }
            return done.copy(stock = passed.stock, products = passed.products)
        }

        /** What speaks against the event, unless the server took it in an earlier attempt. */
        private suspend fun objection(latest: String?): RemoteDelivery? {
            if (latest == event.eventId) return null
            // Written back unchanged: only then is it certain that the server has just this, and not the SDK.
            val row = sale.change {}.value as? Map<*, *>
            if (event.eventType == "CREATE") return if (row == null && latest == null) null else RemoteDelivery.NumberTaken
            if (row == null) {
                isMissing = latest == null
                return if (isMissing) null else RemoteDelivery.Superseded(if (event.eventType == "DELETE") "" else "DELETED")
            }
            val change = inRealtime.firstOrNull { it.path == "transactions/${event.aggregateId}" }
            val before = change?.before ?: return null
            if (change.after != null || event.eventType == "DELETE") {
                if (!MONEY.all { ConditionalProtocol.matches(row.financial(it), before.financial(it)) }) return RemoteDelivery.Superseded("CHANGED")
            }
            // The same amount for other goods. Sales from before the queue may have their lines in Firestore only.
            if (latest != null) {
                val added = inRealtime.filter { it.before == null }.mapTo(HashSet()) { it.path }
                val lines = payload.local.invoices.map { "invoice_items/${it.id}" }.filter { it !in added } +
                    inRealtime.filter { it.path.startsWith("invoice_items/") && it.after == null }.map { it.path }
                val there = coroutineScope { lines.map { async { shop.child(it).get().await().exists() } }.awaitAll() }
                if (there.any { !it }) return RemoteDelivery.Superseded("CHANGED")
            }
            return if (knewEverything(before)) null else RemoteDelivery.Superseded("CHANGED")
        }

        /**
         * A sale, its lines and its returns arrive on a device one after the other, and it can be changed in between: with a
         * return that this device did not know, the old amount would come back. The amounts tell when to look at the lists.
         * After the answer about the sale, the lists that the SDK keeps are at least as new as the sale.
         */
        private suspend fun knewEverything(before: Map<String, Any?>): Boolean {
            fun number(value: Any?) = (value as? Number)?.toDouble() ?: 0.0
            val added = inRealtime.filter { it.before == null }.mapTo(HashSet()) { it.path }
            fun removed(list: String, amount: String) = inRealtime.filter { it.path.startsWith("$list/") && it.after == null }
                .associate { it.path.substringAfter('/') to number(it.before?.get(amount)) }
            val returns = payload.local.returns.orEmpty().filter { "return_invoices/${it.id}" !in added }.associate { it.id to it.totalRefund } + removed("return_invoices", "totalRefund")
            val lines = payload.local.invoices.filter { "invoice_items/${it.id}" !in added }.associate { it.id to it.totalPrice } + removed("invoice_items", "totalPrice")
            val full = number(before.financial("originalAmount"))
            val sameReturns = abs(full - number(before["amount"]) - returns.values.sum()) < CENT && returns.isEmpty() == (before.financial("returnStatus") == "NONE")
            val sameLines = if (inRealtime.none { it.path.startsWith("invoice_items/") }) before["hasItems"] != true || lines.isNotEmpty() else abs(full - lines.values.sum()) < CENT
            return (sameReturns || isAll("return_invoices", "originalTransactionId", returns.keys)) && (sameLines || isAll("invoice_items", "transactionId", lines.keys))
        }

        private suspend fun isAll(list: String, sale: String, known: Set<String>) = shop.child(list).get().await().children
            .none { (it.child(sale).value as? Number)?.toLong() == event.aggregateId && it.key !in known }

        private fun Map<*, *>.financial(field: String): Any? = when (field) {
            "originalAmount" -> this[field] ?: this["amount"]
            "returnStatus" -> this[field] ?: "NONE"
            "isPaid" -> this[field] ?: false
            else -> this[field]
        }

        /** The one transaction that decides whether the event counts, and changes the stock. */
        private suspend fun pass(latest: String?, objection: RemoteDelivery?): Passed = try {
            pass(latest, objection, false)
        } catch (failure: Exception) {
            // The stock of a product that never arrived itself.
            if (generateSequence<Throwable>(failure) { it.cause }.take(16).none { it is FirebaseFirestoreException && it.code == FirebaseFirestoreException.Code.NOT_FOUND }) throw failure
            pass(latest, objection, true)
        }

        private suspend fun pass(latest: String?, objection: RemoteDelivery?, careful: Boolean): Passed {
            val receipt = firestore.document("$prefix/_sale_events/${event.eventId}")
            val head = firestore.document("$prefix/_sale_heads/${event.aggregateId}")
            val units = inFirestore.filter { it.unitId() != null }
            val lists = (inFirestore - units.toSet()).map { firestore.document("$prefix/${it.path}") to it.after } +
                if (!isMissing) emptyList() else payload.local.invoices.map { firestore.document("$prefix/invoice_items/${it.id}") to it.toRow() + ("merchantId" to event.merchantId) }
            val inOne = units.size * 2 + lists.size + 2 <= MOST_WRITES
            return firestore.runTransaction { transaction ->
                val taken = transaction.get(receipt).exists()
                val current = if (isSale) transaction.get(head) else null
                val stock = units.associateWith { transaction.get(firestore.document("$prefix/${it.path}")) }
                if (taken) return@runTransaction Passed((current?.getLong("revision") ?: 0), current?.getString("eventId") == event.eventId,
                    stock.values.mapNotNull { row -> row.getDouble("quantityInStock")?.let { row.id to it } }.toMap(), emptySet(), if (inOne) emptyList() else lists)
                objection?.let { throw Refusal(it) }
                if (isSale && current?.getString("eventId") != latest)
                    throw Refusal(if (event.eventType == "CREATE") RemoteDelivery.NumberTaken else RemoteDelivery.Superseded("CHANGED"))
                val changed = units.filter { stock.getValue(it).exists() }
                val products = changed.mapTo(LinkedHashSet()) { it.path.split('/')[1] }
                val there = if (!careful) products else products.filterTo(LinkedHashSet()) { transaction.get(firestore.document("$prefix/products/$it")).exists() }
                val after = HashMap<String, Double>()
                units.forEach { change ->
                    val row = stock.getValue(change)
                    val content = change.after ?: return@forEach
                    val had = row.getDouble("quantityInStock") ?: 0.0
                    val has = if (!row.exists() || change.replaces) (content["quantityInStock"] as Number).toDouble() else exactSum(had, change.difference("quantityInStock"))
                    when {
                        row.exists() -> transaction.update(row.reference, "quantityInStock", has)
                        // Without its name it is a unit that another device removed from the catalog.
                        "unitLabel" in content -> transaction.set(row.reference, content)
                        else -> return@forEach
                    }
                    after[row.id] = has
                }
                // The other devices watch the products, not each of their units.
                there.forEach { transaction.update(firestore.document("$prefix/products/$it"), "updatedAt", FieldValue.increment(1)) }
                if (inOne) lists.forEach { (row, content) -> if (content == null) transaction.delete(row) else transaction.set(row, content) }
                val revision = (current?.getLong("revision") ?: 0) + 1
                if (isSale) transaction.set(head, mapOf("revision" to revision, "eventId" to event.eventId))
                transaction.set(receipt, ConditionalProtocol.receipt(event))
                Passed(revision, true, after, there, if (inOne) emptyList() else lists)
            }.await()
        }

        /** The boxes one by one, each with what it has now, and then everything else at once. */
        private suspend fun rows() {
            val balances = coroutineScope {
                inRealtime.mapNotNull { change -> change.boxId()?.let { id -> async { id to money(id, change) } } }.awaitAll()
            }.toMap()
            val rows = HashMap<String, Any?>()
            val cash = inRealtime.filter { it.path.startsWith("cash_box_movements/") }
            inRealtime.filter { it.boxId() == null }.forEach { change ->
                val after = change.after
                val before = change.before
                val box = after?.get("cashBoxId")
                when {
                    after == null -> rows[change.path] = null
                    change in cash && balances[box] != null && cash.count { it.after?.get("cashBoxId") == box } == 1 -> rows[change.path] = after + ("balanceAfter" to balances[box])
                    before == null || isMissing -> rows[change.path] = after
                    // Whatever this device did not change stays as another one left it.
                    else -> (before.keys + after.keys).filter { !ConditionalProtocol.matches(after[it], before[it]) }.forEach { rows["${change.path}/$it"] = after[it] }
                }
            }
            if (isMissing && event.eventType != "DELETE") payload.local.invoices.forEach { rows["invoice_items/${it.id}"] = it.toRow() }
            rows["_sale_events/${event.eventId}"] = ConditionalProtocol.receipt(event)
            shop.updateChildren(rows).await()
        }

        /**
         * Each box remembers the last event of each device in `_applied`. That is enough to recognize an event that is sent
         * again: a device sends the next one only after the answer to this one.
         */
        private suspend fun money(id: String, change: RemoteChange): Double? {
            val after = change.after ?: return null
            val before = change.before
            val stamp = (after["updatedAt"] as? Number)?.toLong()
            val device = device()
            var refused = false
            val box = shop.child("cash_boxes/$id").change { data ->
                refused = false
                val row = data.value as? Map<*, *>
                when {
                    data.child("_applied").children.any { it.value == event.eventId } -> return@change
                    row == null || change.replaces -> data.value = after
                    // Both counted the money at the beginning, and the first count is the one that stays.
                    before?.get("initialBalanceSetAt") == null && after["initialBalanceSetAt"] != null && row["initialBalanceSetAt"] != null -> refused = true
                    else -> {
                        data.child("currentBalance").value = exactSum((row["currentBalance"] as? Number)?.toDouble() ?: 0.0, change.difference("currentBalance"))
                        data.child("updatedAt").value = stamp
                        listOf("initialBalance", "initialBalanceSetAt").filter { !ConditionalProtocol.matches(after[it], before?.get(it)) }.forEach { data.child(it).value = after[it] }
                    }
                }
                if (!refused) data.child("_applied/$device").value = event.eventId
            }
            if (refused) throw Refusal(RemoteDelivery.Superseded("INITIAL_BALANCE"))
            return (box.child("currentBalance").value as? Number)?.toDouble()
        }

        private suspend fun DatabaseReference.change(update: (MutableData) -> Unit) = change(open, update)
    }

    /** [isLatest]: no other device has changed the sale after this event. [lists]: rows that did not fit into the transaction. */
    private class Passed(val revision: Long = 0, val isLatest: Boolean = true, val stock: Map<String, Double> = emptyMap(),
        val products: Set<String> = emptySet(), val lists: List<Pair<DocumentReference, Map<String, Any?>?>> = emptyList())

    private class Refusal(val delivery: RemoteDelivery) : RuntimeException("Refused")
    private fun Throwable.refusal() = generateSequence(this) { it.cause }.take(16).filterIsInstance<Refusal>().firstOrNull()

    private fun InvoiceItemEntity.toRow(): Map<String, Any?> = mapOf("id" to id, "transactionId" to transactionId, "productId" to productId, "productName" to productName,
        "unitId" to unitId, "unitLabel" to unitLabel, "quantity" to quantity, "pricePerUnit" to pricePerUnit, "totalPrice" to totalPrice)

    private companion object {
        const val MOST_WRITES = 450
        const val CENT = 0.005
        /** Two changes of these cannot both be right. A note or a date can be changed by both. */
        val MONEY = listOf("amount", "originalAmount", "isPaid", "paymentMethodId", "returnStatus")
    }
}
