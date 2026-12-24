package com.trader.salesmanager.desktop

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.ui.reports.ReportsUiState
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsUiState
import com.trader.salesmanager.util.export.ExcelReports
import com.trader.salesmanager.util.pdf.CustomerStatementPdfGenerator
import com.trader.salesmanager.util.pdf.InvoicePdfGenerator
import com.trader.salesmanager.util.pdf.ReportPdfGenerator
import com.trader.salesmanager.util.pdf.core.DesktopPdfPrinter
import com.trader.salesmanager.util.pdf.core.PdfPageSink
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the screens hand to the computer: files, the printer and links. One file is made at a time. */
@Stable
class DesktopActions(
    private val scope: CoroutineScope,
    /** Shows a short message in the window. */
    private val show: (Message) -> Unit,
    private val pdf: PdfSaver = PdfSaver(),
    private val excel: FileSaver = FileSaver("حفظ Excel", ".xlsx"),
    private val printer: (File, String) -> Boolean = DesktopPdfPrinter::print,
    private val browse: (URI) -> Unit = { Desktop.getDesktop().browse(it) },
    private val openFile: (File) -> Unit = { Desktop.getDesktop().open(it) }
) {
    var isExporting by mutableStateOf(false)
        private set

    fun saveInvoice(sale: TransactionDetailsUiState, storeName: String) =
        make { invoice(sale, storeName)?.let { (name, render) -> saved(pdf.save(name, render)) } }

    fun printInvoice(sale: TransactionDetailsUiState, storeName: String) =
        make { invoice(sale, storeName)?.let { (name, render) -> print(name, render) } }

    fun saveStatement(customer: Customer, transactions: List<Transaction>, storeName: String) = make {
        val data = CustomerStatementPdfGenerator.StatementPdfData(customer, transactions, storeName)
        saved(pdf.save("كشف_${customer.name}") { CustomerStatementPdfGenerator.render(data, it) })
    }

    fun saveReport(data: ReportPdfGenerator.MonthlyReportPdfData) = make { saved(pdf.save(name(data)) { ReportPdfGenerator.render(data, it) }) }

    fun printReport(data: ReportPdfGenerator.MonthlyReportPdfData) = make { print(name(data)) { ReportPdfGenerator.render(data, it) } }

    fun saveSales(report: ReportsUiState, storeName: String) = make {
        saved(excel.save("تقرير_المبيعات") {
            ExcelReports.salesReport(
                report.filteredTransactions, report.period.name, storeName, report.dailySales, report.topSpenders, report.paymentShares
            ).write(it)
        })
    }

    fun saveStock(products: List<ProductWithUnits>, storeName: String) =
        make { saved(excel.save("تقرير_المخزون") { ExcelReports.inventory(products, storeName).write(it) }) }

    private fun say(text: String) = show(Message(text))

    /** [file] is null when the user closed the dialog without choosing a place. */
    private fun saved(file: File?) {
        if (file == null) return
        show(Message("تم حفظ الملف: ${file.name}", "فتح الملف") {
            try { openFile(file) } catch (_: Exception) { say("لا يوجد برنامج لفتح هذا الملف") }
        })
    }

    /** Opens WhatsApp, the browser or the program for phone calls. */
    fun open(link: String) {
        try {
            browse(URI(link))
        } catch (_: Exception) {
            say("لا يوجد برنامج لفتح الرابط")
        }
    }

    fun call(phone: String) = open("tel:" + phone.filter { it.isDigit() || it == '+' })

    fun shareText(text: String) = open("https://wa.me/?text=${URLEncoder.encode(text, Charsets.UTF_8).replace("+", "%20")}")

    private fun invoice(sale: TransactionDetailsUiState, storeName: String): Pair<String, (PdfPageSink) -> Unit>? {
        val transaction = sale.transaction ?: return null
        val data = InvoicePdfGenerator.InvoicePdfData(
            transaction, sale.invoiceItems, sale.customer, storeName, priorDebtBalance = sale.priorDebtBalance,
            currentDebtBalance = sale.currentDebtBalance, returnSummary = sale.returnSummary
        )
        return "فاتورة_${transaction.id}" to { InvoicePdfGenerator.render(data, it) }
    }

    private fun name(data: ReportPdfGenerator.MonthlyReportPdfData) = "تقرير_${data.year}_${data.month + 1}"

    private suspend fun print(name: String, render: (PdfPageSink) -> Unit) = withContext(Dispatchers.IO) {
        val folder = Files.createTempDirectory("salesmanager-print").toFile()
        try {
            val file = File(folder, "print.pdf")
            writePdf(file, render)
            printer(file, name)
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun make(work: suspend () -> Unit) {
        if (isExporting) return
        isExporting = true
        scope.launch {
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                say("تعذّر حفظ الملف. قد يكون مفتوحًا في برنامج آخر.")
            } catch (_: java.awt.print.PrinterException) {
                say("تعذّرت الطباعة. تأكد من توصيل الطابعة.")
            } catch (_: Exception) {
                say("فشل التصدير")
            } finally {
                isExporting = false
            }
        }
    }
}
