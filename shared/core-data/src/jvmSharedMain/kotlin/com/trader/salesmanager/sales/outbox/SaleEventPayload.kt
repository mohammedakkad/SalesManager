package com.trader.salesmanager.sales.outbox

import androidx.annotation.Keep
import com.trader.core.data.local.entity.*

/**
 * [own]: this device had changed the row outside the queue and the server may not have that yet: a corrected cash box,
 * counted stock, a new product. The server's value is then not compared with [before], as in the direct upload of such
 * a change; otherwise the first sale after it would look like a conflict with another device, and block the queue.
 *
 * [replaces]: the number was changed by a version of the application that did not queue such changes, and it never reached
 * the server. Nobody knows the difference any more, so the number itself is sent.
 */
@Keep
data class RemoteChange(val backend: String, val path: String, val before: Map<String, Any?>?, val after: Map<String, Any?>?, val own: Boolean = false,
    val replaces: Boolean = false)
/** Version 1 is compared with the server, version 2 is added to what the server has: see SharedShopDelivery. */
@Keep
data class SalePayload(val version: Int = 1, val changes: List<RemoteChange>, val local: SaleLocalState)
@Keep
data class SaleLocalState(val transaction: TransactionEntity?, val invoices: List<InvoiceItemEntity>,
    val units: List<ProductUnitEntity>, val stock: List<StockMovementEntity>, val boxes: List<CashBoxEntity>,
    val cash: List<CashBoxMovementEntity>, val returns: List<ReturnInvoiceEntity> = emptyList())
