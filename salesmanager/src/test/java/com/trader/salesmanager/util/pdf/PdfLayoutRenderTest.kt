package com.trader.salesmanager.util.pdf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.util.pdf.core.PdfFonts
import com.trader.salesmanager.util.pdf.core.asPdfImage
import com.trader.salesmanager.util.pdf.core.install
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the real generators through native Robolectric graphics into bitmaps (PNG previews in
 * build/pdf-previews) and runs the shared [PdfLayoutTests] on them. This complements, and
 * does not replace, the device PdfDocument + PDFBox verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfLayoutRenderTest : PdfLayoutTests() {
    private val out = File("build/pdf-previews")

    @Before fun fonts() {
        PdfFonts.install(ApplicationProvider.getApplicationContext())
        assertTrue("Bundled Arabic font must load", PdfFonts.isInstalled)
    }

    override fun sink(name: String) = BitmapPageSink(out, name)

    override fun logo(width: Int, height: Int) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(16, 185, 129)) }.asPdfImage()

    @Test fun pdfOutputIsIdenticalOnEnglishAndArabicDevices() {
        val device = java.util.Locale.getDefault()
        fun render(tag: String): List<Bitmap> {
            org.robolectric.RuntimeEnvironment.setQualifiers(tag)
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag(tag))
            val sink = sink("locale-$tag")
            CustomerStatementPdfGenerator.render(CustomerStatementPdfGenerator.StatementPdfData(
                Customer(7, "سامر", phone = "0599123456"),
                (1..30).map { Transaction(id = 500L + it, customerId = 7, amount = it * 3.75, isPaid = it % 3 == 0, date = printedAt + it * 86_400_000L) },
                "متجر النور", printedAt = printedAt), sink)
            return sink.pages
        }
        try {
            val arabic = render("ar"); val english = render("en")
            assertEquals(arabic.size, english.size)
            arabic.zip(english).forEachIndexed { i, (a, e) -> assertTrue("Page ${i + 1} differs between ar and en", a.sameAs(e)) }
        } finally { java.util.Locale.setDefault(device) }
    }
}
