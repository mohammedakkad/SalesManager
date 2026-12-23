package com.trader.salesmanager.util.pdf

import android.graphics.Bitmap
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.ReturnSummary
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.util.pdf.core.AndroidPdfPageSink
import com.trader.salesmanager.util.pdf.core.asPdfImage
import com.trader.salesmanager.util.pdf.design.PdfOptions
import java.io.File

// Writes the shared documents into files with Android's PdfDocument.

fun InvoicePdfGenerator.generate(
    cacheDir: File,
    transaction: Transaction,
    items: List<InvoiceItem>,
    customer: Customer?,
    storeName: String,
    logo: Bitmap? = null,
    priorDebtBalance: Double? = null,
    currentDebtBalance: Double? = null,
    returnSummary: ReturnSummary = ReturnSummary.NONE,
    options: PdfOptions = PdfOptions.DEFAULT
): File = write(File(cacheDir, "invoice_${transaction.id}.pdf")) { sink ->
    render(
        InvoicePdfGenerator.InvoicePdfData(transaction, items, customer, storeName, logo?.asPdfImage(), priorDebtBalance,
            currentDebtBalance, returnSummary, options),
        sink
    )
}

fun CustomerStatementPdfGenerator.generate(
    cacheDir: File,
    customer: Customer,
    transactions: List<Transaction>,
    storeName: String,
    options: PdfOptions = PdfOptions.DEFAULT
): File = write(File(cacheDir, "statement_${customer.id}.pdf")) { sink ->
    render(CustomerStatementPdfGenerator.StatementPdfData(customer, transactions, storeName, options), sink)
}

fun ReportPdfGenerator.generate(cacheDir: File, data: ReportPdfGenerator.MonthlyReportPdfData): File {
    val name = "monthly_report_${data.year}_${(data.month + 1).toString().padStart(2, '0')}.pdf"
    return write(File(cacheDir, name)) { sink -> render(data, sink) }
}

private inline fun write(file: File, render: (AndroidPdfPageSink) -> Unit): File {
    val sink = AndroidPdfPageSink()
    try {
        render(sink)
        return sink.writeTo(file)
    } finally {
        sink.close()
    }
}
