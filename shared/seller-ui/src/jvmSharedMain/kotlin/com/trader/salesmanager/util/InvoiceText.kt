package com.trader.salesmanager.util

import com.trader.core.util.format.AppNumberFormat
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.PaymentType
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.ui.inventory.invoice.formatAmount
import com.trader.salesmanager.ui.inventory.invoice.formatQty
import java.util.Date

/** The invoice as a chat message. */
fun invoiceText(
    transaction: Transaction,
    items: List<InvoiceItem>,
    storeName: String
): String {
    val displayName = storeName.ifBlank { "المتجر" }
    val dateStr = AppNumberFormat.formatDate("dd/MM/yyyy - hh:mm a", Date(transaction.date))

    return buildString {
        appendLine("🧾 *فاتورة من $displayName*")
        appendLine("━━━━━━━━━━━━━━━━━━━━")
        if (transaction.id > 0) appendLine("🔢 *رقم الفاتورة:* ${transaction.id}")
        appendLine("📅 *التاريخ:* $dateStr")
        appendLine("👤 *الزبون:* ${transaction.customerName}")
        appendLine()

        if (items.isNotEmpty()) {
            appendLine(if (transaction.amountChanged) "*الأصناف قبل الإرجاع:*" else "*الأصناف:*")
            items.forEach { item ->
                appendLine(
                    "• ${item.productName} (${item.unitLabel}) × ${item.quantity.formatQty()} = ₪${item.totalPrice.formatAmount()}"
                )
            }
            appendLine("━━━━━━━━━━━━━━━━━━━━")
        }

        if (transaction.amountChanged) {
            // Presentation of persisted values only; the transaction amount is already net.
            appendLine("💰 *المبلغ الأصلي:* ₪${transaction.originalAmount.formatAmount()}")
            appendLine("↩ *المرتجع:* ₪${(transaction.originalAmount - transaction.amount).formatAmount()}")
            appendLine("💰 *الإجمالي الصافي:* ₪${transaction.amount.formatAmount()}")
        } else {
            appendLine("💰 *الإجمالي:* ₪${transaction.amount.formatAmount()}")
        }
        val paymentStr = when (transaction.paymentType) {
            PaymentType.CASH   -> "✅ كاش"
            PaymentType.DEBT   -> "📋 دين"
            PaymentType.BANK   -> "🏦 بنك"
            PaymentType.WALLET -> "💳 محفظة"
            PaymentType.OTHER  -> "💰 أخرى"
        }
        appendLine("💳 *طريقة الدفع:* $paymentStr")
        if (transaction.isPaid) appendLine("✅ *الحالة:* مدفوع")
        else appendLine("⏳ *الحالة:* غير مدفوع")
        if (transaction.note.isNotEmpty()) {
            appendLine()
            appendLine("📝 *ملاحظة:* ${transaction.note}")
        }
        appendLine()
        appendLine("_شكراً لتعاملك معنا_ 🙏")
    }
}
