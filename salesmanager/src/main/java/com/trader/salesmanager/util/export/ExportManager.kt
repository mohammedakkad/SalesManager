package com.trader.salesmanager.util.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.model.ReturnSummary
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.ui.reports.CustomerRank
import com.trader.salesmanager.ui.reports.DaySalesEntry
import com.trader.salesmanager.ui.reports.PaymentShare
import com.trader.salesmanager.util.pdf.CustomerStatementPdfGenerator
import com.trader.salesmanager.util.pdf.InvoicePdfGenerator
import com.trader.salesmanager.util.pdf.ReportPdfGenerator
import com.trader.salesmanager.util.pdf.generate
import java.io.File

/**
 * مدير التصدير الشامل — PDF + Excel بدون مكتبات خارجية.
 *
 * PDF: يستخدم android.graphics.pdf.PdfDocument مع Canvas
 * Excel: يستخدم XlsxWriter المخصص (ZIP + OpenXML)
 */
object ExportManager {

    // ── ألوان المشروع ─────────────────────────────────────────


    // ══════════════════════════════════════════════════════════
    // 1. PDF — فاتورة عملية واحدة
    // ══════════════════════════════════════════════════════════
    fun generateInvoicePdf(
        cacheDir: File,
        transaction: Transaction,
        items: List<InvoiceItem>,
        storeName: String,
        customer: Customer? = null,
        logo: Bitmap? = null,
        priorDebtBalance: Double? = null,
        currentDebtBalance: Double? = null,
        returnSummary: ReturnSummary = ReturnSummary.NONE
    ): File = InvoicePdfGenerator.generate(
        cacheDir = cacheDir,
        transaction = transaction,
        items = items,
        customer = customer,
        storeName = storeName,
        logo = logo,
        priorDebtBalance = priorDebtBalance,
        currentDebtBalance = currentDebtBalance,
        returnSummary = returnSummary
    )

    fun generateMonthlyReportPdf(
        cacheDir: File,
        data: ReportPdfGenerator.MonthlyReportPdfData
    ): File = ReportPdfGenerator.generate(cacheDir, data)

    // ══════════════════════════════════════════════════════════
    // 2. PDF — كشف حساب عميل
    // ══════════════════════════════════════════════════════════
    fun generateCustomerStatementPdf(
        cacheDir: File,
        customer: Customer,
        transactions: List<Transaction>,
        storeName: String
    ): File = CustomerStatementPdfGenerator.generate(cacheDir, customer, transactions, storeName)

    // ══════════════════════════════════════════════════════════
    // 3. Excel — تقرير المبيعات
    // ══════════════════════════════════════════════════════════
    fun generateSalesReportExcel(
        cacheDir: File,
        transactions: List<Transaction>,
        periodLabel: String,
        storeName: String,
        dailySales: List<DaySalesEntry>,
        topSpenders: List<CustomerRank>,
        paymentShares: List<PaymentShare>
    ): File = File(cacheDir, "sales_report_${System.currentTimeMillis()}.xlsx")
        .also { ExcelReports.salesReport(transactions, periodLabel, storeName, dailySales, topSpenders, paymentShares).write(it) }

    // ══════════════════════════════════════════════════════════
    // 4. Excel — تقرير المخزون
    // ══════════════════════════════════════════════════════════
    fun generateInventoryExcel(
        cacheDir: File,
        products: List<ProductWithUnits>,
        storeName: String
    ): File = File(cacheDir, "inventory_${System.currentTimeMillis()}.xlsx")
        .also { ExcelReports.inventory(products, storeName).write(it) }

    // ══════════════════════════════════════════════════════════
    // مشاركة الملفات
    // ══════════════════════════════════════════════════════════
    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة الملف").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareToWhatsApp(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            `package` = "com.whatsapp"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            shareFile(context, file, mimeType)
        }
    }

    fun saveToDownloads(context: Context, file: File, displayName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val mimeType = if (file.extension == "pdf") "application/pdf" else
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                val values = android.content.ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                var published = false
                try {
                    val output = resolver.openOutputStream(uri) ?: return false
                    output.use { out -> file.inputStream().use { input -> input.copyTo(out) } }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    published = resolver.update(uri, values, null, null) > 0
                    published
                } finally {
                    if (!published) runCatching { resolver.delete(uri, null, null) }
                }
            } else {
                val dest = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), displayName)
                file.copyTo(dest, overwrite = true)
                true
            }
        } catch (_: Exception) { false }
    }
}
