package com.trader.salesmanager.util

import android.content.Context
import android.content.Intent
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.Transaction

object InvoiceSharer {

    /**
     * يقرأ اسم المحل من DataStore ثم يشارك الفاتورة.
     * يُستدعى من Composable لذا لا نستخدم runBlocking هنا —
     * بل نمرر storeName كمعامل من الـ UI.
     */
    fun shareInvoice(
        context: Context,
        transaction: Transaction,
        items: List<InvoiceItem>,
        storeName: String   // ← يُمرَّر من الـ UI عبر collectAsStateWithLifecycle
    ) {
        val text = buildInvoiceText(transaction, items, storeName)
        openWhatsApp(context, text)
    }

    fun buildInvoiceText(transaction: Transaction, items: List<InvoiceItem>, storeName: String): String =
        invoiceText(transaction, items, storeName)

    private fun openWhatsApp(context: Context, text: String) {
        val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            `package` = "com.whatsapp"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            context.startActivity(whatsappIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent.createChooser(fallbackIntent, "مشاركة الفاتورة")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
        }
    }
}
