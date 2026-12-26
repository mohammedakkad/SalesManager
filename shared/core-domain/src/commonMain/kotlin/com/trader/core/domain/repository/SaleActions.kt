package com.trader.core.domain.repository

import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.Transaction

/**
 * The commands that change a sale together with its stock, cash and invoice lines, in one database transaction.
 * [operationId] makes a command idempotent: repeating it has no second effect.
 */
interface SaleActions {
    suspend fun create(operationId: String, merchantId: String, sale: Transaction, items: List<InvoiceItem>): Long

    /** [expected] is the sale the user edited; [items] null keeps the lines. */
    suspend fun edit(operationId: String, merchantId: String, expected: Transaction, sale: Transaction, items: List<InvoiceItem>?): Long

    suspend fun delete(operationId: String, merchantId: String, expected: Transaction): Long
}

/** The money of a paid sale has no box to go to or to come back from: its payment method was deleted, and the box with it. */
class CashBoxMissing : IllegalStateException("Cash box is not provisioned locally")
