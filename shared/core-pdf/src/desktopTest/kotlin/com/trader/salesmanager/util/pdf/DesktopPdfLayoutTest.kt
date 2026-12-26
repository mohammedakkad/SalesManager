package com.trader.salesmanager.util.pdf

import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.util.pdf.core.DesktopPdfPageSink
import com.trader.salesmanager.util.pdf.core.PdfImage
import com.trader.salesmanager.util.pdf.core.PdfPageSink
import com.trader.salesmanager.util.pdf.core.TestFonts
import com.trader.salesmanager.util.pdf.core.asPdfImage
import java.awt.image.BufferedImage
import java.io.File
import java.util.Locale
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.PDFRenderer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The shared layout tests with real PDF files of the desktop; pages are counted in the file that was written. */
class DesktopPdfLayoutTest : PdfLayoutTests() {
    @get:Rule val folder = TemporaryFolder()
    private val open = mutableListOf<DesktopPdfPageSink>()

    private inner class FileSink(name: String, private val sink: DesktopPdfPageSink = DesktopPdfPageSink(TestFonts.bundled)) :
        PageSink, PdfPageSink by sink {
        private val target = File(folder.root, "$name.pdf")
        val file by lazy { sink.writeTo(target) }
        init { open += sink }
        override fun drawnPages() = Loader.loadPDF(file).use { it.numberOfPages }
    }

    @After fun close() = open.forEach { it.close() }

    override fun sink(name: String): PageSink = FileSink(name)
    override fun logo(width: Int, height: Int): PdfImage = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).asPdfImage()

    @Test fun pdfOutputIsIdenticalOnEnglishAndArabicComputers() {
        val computer = Locale.getDefault()
        fun render(tag: String): List<IntArray> {
            Locale.setDefault(Locale.forLanguageTag(tag))
            val sink = FileSink("locale-$tag")
            CustomerStatementPdfGenerator.render(CustomerStatementPdfGenerator.StatementPdfData(
                Customer(7, "سامر", phone = "0599123456"),
                (1..30).map { Transaction(id = 500L + it, customerId = 7, amount = it * 3.75, isPaid = it % 3 == 0, date = printedAt + it * 86_400_000L) },
                "متجر النور", printedAt = printedAt), sink)
            return Loader.loadPDF(sink.file).use { pdf ->
                (0 until pdf.numberOfPages).map { PDFRenderer(pdf).renderImage(it).run { getRGB(0, 0, width, height, null, 0, width) } }
            }
        }
        try {
            val arabic = render("ar-EG"); val english = render("en-US")
            assertEquals(arabic.size, english.size)
            arabic.zip(english).forEachIndexed { i, (a, e) -> assertArrayEquals("Page ${i + 1}", a, e) }
        } finally { Locale.setDefault(computer) }
    }
}
