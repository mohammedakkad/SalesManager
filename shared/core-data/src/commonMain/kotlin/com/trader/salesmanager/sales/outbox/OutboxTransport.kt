package com.trader.salesmanager.sales.outbox

import com.trader.core.data.local.entity.SaleOutboxEntity

sealed class RemoteDelivery {
    data class Applied(val receipt: String): RemoteDelivery()
    data class Conflict(val reason: String): RemoteDelivery()
}
fun interface OutboxTransport { suspend fun deliver(event: SaleOutboxEntity): RemoteDelivery }
