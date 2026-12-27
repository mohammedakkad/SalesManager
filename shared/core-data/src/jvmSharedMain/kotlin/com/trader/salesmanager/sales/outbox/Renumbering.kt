package com.trader.salesmanager.sales.outbox

/** The same sale with another number, in every row that names it. */
internal fun SalePayload.renumbered(old: Long, new: Long): SalePayload {
    fun Map<String, Any?>.renumbered(field: String) = if ((this[field] as? Number)?.toLong() == old) this + (field to new) else this
    fun rows(path: String): String = when (path.substringBefore('/')) {
        "transactions" -> "id"
        "invoice_items" -> "transactionId"
        "return_invoices" -> "originalTransactionId"
        else -> "relatedTransactionId"
    }
    return copy(
        changes = changes.map { change ->
            val field = rows(change.path)
            change.copy(path = if (change.path == "transactions/$old") "transactions/$new" else change.path,
                before = change.before?.renumbered(field), after = change.after?.renumbered(field))
        },
        local = local.copy(
            transaction = local.transaction?.let { if (it.id == old) it.copy(id = new) else it },
            invoices = local.invoices.map { it.copy(transactionId = new) },
            stock = local.stock.map { it.copy(relatedTransactionId = new) },
            cash = local.cash.map { it.copy(relatedTransactionId = new) },
            returns = local.returns.orEmpty().map { it.copy(originalTransactionId = new) },
        ),
    )
}
