package com.trader.salesmanager.util.pdf

import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.DebtAging
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.Transaction
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.util.pdf.core.PdfAlignment
import com.trader.salesmanager.util.pdf.core.PdfCanvas
import com.trader.salesmanager.util.pdf.core.PdfImage
import com.trader.salesmanager.util.pdf.core.PdfPageSink
import com.trader.salesmanager.util.pdf.core.PdfPaint
import com.trader.salesmanager.util.pdf.core.PdfTextLayout
import com.trader.salesmanager.util.pdf.core.PdfTextMeasurer
import com.trader.salesmanager.util.pdf.design.PdfOptions
import com.trader.salesmanager.util.pdf.design.PdfTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shared documents on any platform, with a text engine that gives every line the same height. */
class SharedPdfDocumentsTest {
    private class Line(val text: String) : PdfTextLayout { override val height = 12 }

    private class Page : PdfCanvas {
        val texts = mutableListOf<String>()
        var images = 0
        var rotation = 0f
        override fun drawColor(color: Int) = Unit
        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: PdfPaint) = Unit
        override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: PdfPaint) = Unit
        override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: PdfPaint) = Unit
        override fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, paint: PdfPaint) = Unit
        override fun drawCircleImage(image: PdfImage, cx: Float, cy: Float, radius: Float, clipRadius: Float) { images++ }
        override fun drawText(layout: PdfTextLayout, left: Float, top: Float) { texts += (layout as Line).text }
        override fun rotated(degrees: Float, px: Float, py: Float, draw: (PdfCanvas) -> Unit) { rotation = degrees; draw(this) }
    }

    private class Sink : PdfPageSink {
        val pages = mutableListOf<Page>()
        private var open = false
        override val measurer = object : PdfTextMeasurer {
            override fun layout(text: String, width: Float, style: PdfTextStyle, color: Int, alignment: PdfAlignment, maxLines: Int) = Line(text)
            override fun width(text: String, style: PdfTextStyle) = text.length * style.size / 2
        }
        override fun beginPage(pageNumber: Int, width: Int, height: Int): PdfCanvas {
            check(!open && pageNumber == pages.size + 1); open = true
            return Page().also { pages += it }
        }
        override fun endPage() { check(open); open = false }
    }

    private object Logo : PdfImage { override val width = 4; override val height = 2 }

    @Test fun aLongInvoiceRepeatsItsHeaderAndNumbersEveryPage() {
        val sink = Sink()
        val items = (1..100).map { InvoiceItem(id = "$it", productName = "ITEM-$it", quantity = 1.0, pricePerUnit = 1.0, totalPrice = 1.0) }
        val builder = InvoicePdfGenerator.render(
            InvoicePdfGenerator.InvoicePdfData(Transaction(id = 8, customerId = 7, amount = 100.0, isPaid = false), items, null, "المتجر", Logo,
                options = PdfOptions(watermark = "نسخة")), sink)
        assertTrue(sink.pages.size > 1)
        assertEquals(builder.pageCount, sink.pages.size)
        assertEquals(items.map { it.productName }, sink.pages.flatMap { it.texts }.filter { it.startsWith("ITEM-") })
        sink.pages.forEachIndexed { index, page ->
            assertTrue(page.texts.any { it.endsWith(AppNumberFormat.pageOf(index + 1, sink.pages.size)) })
            assertEquals(1, page.texts.count { it == "نسخة" })
            assertEquals(-30f, page.rotation)
            assertEquals("The logo belongs to the first page", if (index == 0) 1 else 0, page.images)
        }
        assertEquals(100, builder.layoutLog.count { it.kind == "table-row" })
    }

    @Test fun aStatementPrintsEveryTransactionAndItsTotals() {
        val sink = Sink()
        val rows = (1..60).map { Transaction(id = 100L + it, customerId = 7, amount = 2.0, isPaid = it % 2 == 0, date = it * 86_400_000L) }
        CustomerStatementPdfGenerator.render(CustomerStatementPdfGenerator.StatementPdfData(Customer(7, "سامر"), rows, ""), sink)
        val texts = sink.pages.flatMap { it.texts }
        rows.forEach { assertEquals(1, texts.count { text -> text == AppNumberFormat.reference(it.id) }) }
        assertTrue(AppNumberFormat.money(120.0) in texts)
        assertEquals("Paid and unpaid", 2, texts.count { it == AppNumberFormat.money(60.0) })
    }

    @Test fun anEmptyMonthExplainsItsEmptyTable() {
        val sink = Sink()
        ReportPdfGenerator.render(ReportPdfGenerator.MonthlyReportPdfData("", 1, 2026, 0.0, 0.0, 0.0, 0.0,
            DebtAging(0.0, 0.0, 0.0, 0.0, 0, 0, 0, 0), emptyList()), sink)
        assertEquals(1, sink.pages.size)
        assertTrue("لا توجد مبيعات مسجلة خلال هذا الشهر" in sink.pages.single().texts)
    }
}
