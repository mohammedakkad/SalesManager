package com.trader.salesmanager.sales.outbox

import com.trader.core.data.local.entity.SaleOutboxEntity

sealed class RemoteDelivery {
    /** [stock]: what the server has of each unit now; null if the transport does not know. [products]: those whose `updatedAt` it raised by one. */
    data class Applied(val receipt: String, val stock: Map<String, Double>? = null, val products: Set<String> = emptySet()): RemoteDelivery()
    data class Conflict(val reason: String): RemoteDelivery()
    /** Another device of the shop changed the same thing first, and its change stays. Empty [reason]: both did the same. */
    data class Superseded(val reason: String): RemoteDelivery()
    /** Another device gave its own sale the number of this new one. */
    data object NumberTaken: RemoteDelivery()
}
fun interface OutboxTransport { suspend fun deliver(event: SaleOutboxEntity): RemoteDelivery }
