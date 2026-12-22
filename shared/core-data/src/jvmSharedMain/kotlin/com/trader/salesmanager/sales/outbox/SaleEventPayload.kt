package com.trader.salesmanager.sales.outbox

import androidx.annotation.Keep
import com.trader.core.data.local.entity.*

@Keep
data class RemoteChange(val backend: String, val path: String, val before: Map<String, Any?>?, val after: Map<String, Any?>?)
@Keep
data class SalePayload(val version: Int = 1, val changes: List<RemoteChange>, val local: SaleLocalState)
@Keep
data class SaleLocalState(val transaction: TransactionEntity?, val invoices: List<InvoiceItemEntity>,
    val units: List<ProductUnitEntity>, val stock: List<StockMovementEntity>, val boxes: List<CashBoxEntity>,
    val cash: List<CashBoxMovementEntity>, val returns: List<ReturnInvoiceEntity> = emptyList())
