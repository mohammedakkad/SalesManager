package com.trader.salesmanager.util.pdf

import com.trader.core.domain.model.*
import com.trader.salesmanager.util.pdf.core.*
import com.trader.salesmanager.util.pdf.design.PdfOptions
import java.util.Calendar
import java.util.TimeZone

/** The documents of the Android device tests (qa/pdf-verifier checks them by file name), and three in Arabic. */
class PdfDocuments(private val logo: PdfImage) {
    private fun inv(t: Transaction, i: List<InvoiceItem>, c: Customer?, s: String, logo: PdfImage? = null, prior: Double? = null,
            cur: Double? = null, r: ReturnSummary = ReturnSummary.NONE,
            o: PdfOptions = PdfOptions.DEFAULT) =  { k: PdfPageSink -> InvoicePdfGenerator.render(InvoicePdfGenerator.InvoicePdfData(t, i, c, s,
            logo, prior, cur, r, o, AT), k) }
    private fun st(c: Customer, t: List<Transaction>,
            s: String) =  { k: PdfPageSink -> CustomerStatementPdfGenerator.render(CustomerStatementPdfGenerator.StatementPdfData(c, t, s,
            printedAt = AT), k) }
    private fun rep(d: ReportPdfGenerator.MonthlyReportPdfData) = { k: PdfPageSink -> ReportPdfGenerator.render(d, k) }
    val all: Map<String, (PdfPageSink) -> PdfDocumentBuilder> = linkedMapOf(
        "invoice-content" to inv(Transaction(id = 8, customerId = 7, amount = 100.0, isPaid = false, date = 0), listOf(InvoiceItem(id = "i",
            productName = "صنف", quantity = 4.0, pricePerUnit = 25.0, totalPrice = 100.0)), Customer(id = 7, name = "أحمد"), "متجر الاختبار"),
        "invoice-long" to inv(Transaction(id = 8, customerId = 7, amount = 100.0, isPaid = false, date = 0),
            (0..99).map { InvoiceItem(id = "item$it", productName = "ITEM-${it.toString().padStart(3, '0')}", quantity = 1.0, pricePerUnit = 1.0,
            totalPrice = 1.0) }, null,
            "fixture"),
        "customer-statement" to st(Customer(7, "CUSTOMER-STATEMENT", phone = "0500000000"), listOf(Transaction(id = 201, customerId = 7,
            amount = 20.25, isPaid = true, date = 0, paymentMethodName = "CASH"), Transaction(id = 202, customerId = 7, amount = 30.5,
            isPaid = false, date = 1)), "STATEMENT-STORE"),
        "customer-statement-long" to st(Customer(700, "LONG-STATEMENT-CUSTOMER", phone = "0500000000"), (1..60).map { Transaction(id = 21000L + it,
            customerId = 700, amount = it * 1.25, isPaid = it % 2 == 0, date = it * 86400000L,
            paymentMethodName = if (it % 2 == 0) "CASH" else "") }, "LONG-STATEMENT-STORE"),
        "monthly-report" to rep(ReportPdfGenerator.MonthlyReportPdfData("MONTHLY-STORE", 0, 2026, 12345.67, 2345.67, 700.0, 900.0, DebtAging(100.0,
            200.0, 300.0, 400.0, 1, 2, 3, 4),
            (1..31).map { d -> DailySalesProfit(Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, 0, d) }.timeInMillis,
                if (d == 31) 777.25 else d.toDouble(), if (d == 31) 444.50 else d / 2.0) }, generatedAt = AT)),
        "monthly-report-empty" to rep(ReportPdfGenerator.MonthlyReportPdfData("EMPTY-MONTH-STORE", 1, 2026, 0.0, 0.0, 0.0, 0.0, DebtAging(0.0, 0.0,
            0.0, 0.0, 0, 0, 0, 0), emptyList(), generatedAt = AT)),
        "invoice-return-viewmodel" to inv(Transaction(id = 9, customerId = 7, amount = 75.0, originalAmount = 100.0, isPaid = false, date = 0,
            hasItems = true, note = "VM-RETURN-END", returnStatus = TransactionReturnStatus.PARTIALLY_RETURNED, dueDate = 1),
            listOf(InvoiceItem(id = "return-fixture", productId = "product", unitId = "returned-unit", productName = "RETURN-ITEM",
            unitLabel = "PIECE", quantity = 4.0, pricePerUnit = 25.0, totalPrice = 100.0)), Customer(7, "RETURN-CUSTOMER", phone = "0500000000"),
                "RETURN-STORE", null, 10.0, 85.0, ReturnSummary(TransactionReturnStatus.PARTIALLY_RETURNED, 25.0, mapOf("returned-unit" to 1.0))),
        "invoice-manual-bank" to inv(Transaction(301, 7, "MANUAL-CUSTOMER", 31.25, isPaid = true, paymentType = PaymentType.BANK,
            paymentMethodName = "BOUNDARY-BANK", note = "MANUAL-PAYMENT-END", date = 0, hasItems = false), emptyList(), null, ""),
        "invoice-full-return" to inv(Transaction(302, 7, "FULL-RETURN-CUSTOMER", 0.0, originalAmount = 80.0, isPaid = true,
            paymentType = PaymentType.CASH, paymentMethodName = "RETURN-CASH", note = "FULL-RETURN-END", date = 0, hasItems = true,
            returnStatus = TransactionReturnStatus.FULLY_RETURNED),
            listOf(InvoiceItem("full-line", 302, "full-product", "FULL-RETURN-ITEM", "full-unit", "PIECE", 4.0, 20.0, 80.0)), Customer(7,
                "FULL-RETURN-CUSTOMER"), "FULL-RETURN-STORE", r = ReturnSummary(TransactionReturnStatus.FULLY_RETURNED, 80.0,
                mapOf("full-unit" to 4.0))),
        "invoice-fractional-logo" to inv(Transaction(303, 7, "FRACTIONAL-CUSTOMER", 33.75, originalAmount = 39.375, isPaid = false,
            paymentType = PaymentType.WALLET, paymentMethodName = "WEIGHT-WALLET", date = 0, hasItems = true,
            returnStatus = TransactionReturnStatus.PARTIALLY_RETURNED),
            listOf(InvoiceItem("weight-line", 303, "weight-product", "FRACTIONAL-KG", "weight-unit", "KG", 2.625, 15.0, 39.375)), Customer(7,
                "FRACTIONAL-CUSTOMER"), "WEIGHT-STORE", logo, r = ReturnSummary(TransactionReturnStatus.PARTIALLY_RETURNED, 5.625,
                mapOf("weight-unit" to .375))),
        "ar-invoice" to inv(Transaction(id = 1234, customerId = 7, customerName = "سامر", amount = 1033.75, originalAmount = 1039.375,
            isPaid = false, paymentType = PaymentType.DEBT, date = AT, dueDate = AT + 7 * 86_400_000L, hasItems = true,
            note = "يُرجى الاحتفاظ بالفاتورة لأغراض الضمان والاسترجاع خلال أربعة عشر يومًا من تاريخ الشراء، والتواصل على الرقم 0599-123456 أو عبر البريد sales@example.com لأي استفسار (من ٨ صباحًا حتى ٤ مساءً).\nشكرًا لثقتكم!", returnStatus = TransactionReturnStatus.PARTIALLY_RETURNED),
            listOf(InvoiceItem("w", 303, "p", "جبنة بيضاء بلدية كاملة الدسم من مزارع الشمال الطازجة", "weight-unit", "كغ", 2.625, 15.0, 39.375),
                InvoiceItem("x", 303, "q", "Pepsi 330ml علبة", "can", "علبة", 6.0, 2.5, 15.0), InvoiceItem("y", 303, "z",
                "لحم الضأن المُثلَّج (٥ كغ) – الأفضل", "k", "كرتونة", 3.0, 326.458, 979.375)),
            Customer(7, "سامر عبد الله الأشقر", phone = "0599123456"), "بقالة النور والهدى", logo, 10.0, 1043.75,
                ReturnSummary(TransactionReturnStatus.PARTIALLY_RETURNED, 5.625, mapOf("weight-unit" to .375))),
        "ar-print" to inv(Transaction(id = 10, customerId = 7, amount = 45.5, isPaid = true, date = AT, paymentType = PaymentType.WALLET,
            paymentMethodName = "WEIGHT-WALLET محفظة الدفع الإلكتروني للمتجر"), (1..6).map { InvoiceItem(id = "i$it", productName = "صنف رقم $it",
            unitLabel = "قطعة", quantity = 1.0, pricePerUnit = 1.0, totalPrice = 1.0) }, Customer(7, "منى"), "متجر الاختبار",
            o = PdfOptions(printFriendly = true, watermark = "نسخة")),
        "ar-statement" to st(Customer(7, "سامر", phone = "0599123456"), (1..40).map { Transaction(id = 500L + it, customerId = 7, amount = it * 3.75,
            isPaid = it % 3 == 0, date = AT + it * 86_400_000L, paymentMethodName = if (it % 3 == 0) "تحويل بنكي – بنك فلسطين" else "") },
            "متجر النور"))

    companion object {
        const val AT = 1767225600000L
    }
}
