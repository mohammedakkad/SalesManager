package com.trader.salesmanager.util.pdf.core

import com.trader.salesmanager.util.pdf.PdfDocuments
import com.trader.salesmanager.util.pdf.design.PdfTextStyle
import java.awt.image.BufferedImage
import java.io.File
import java.text.Normalizer
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopPdfPageSinkTest {
    @get:Rule val folder = TemporaryFolder()
    private val logo = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB).apply { for (x in 0..15) for (y in 0..15) setRGB(x, y, 0xFF0000FF.toInt()) }

    private fun page(fonts: DesktopPdfFonts = TestFonts.bundled, draw: PdfText.(PdfCanvas) -> Unit): File =
        DesktopPdfPageSink(fonts).use { sink ->
            PdfText(sink.measurer).draw(sink.beginPage(1, 595, 842))
            sink.endPage()
            sink.writeTo(File(folder.root, "page.pdf"))
        }

    private fun <T> File.read(block: (PDDocument) -> T): T = Loader.loadPDF(this).use(block)
    private fun File.text() = read { Normalizer.normalize(PDFTextStripper().getText(it), Normalizer.Form.NFKC) }
        .filterNot { it in '\u2066'..'\u2069' || it in '\u202A'..'\u202E' || it == '\u200E' || it == '\u200F' }.trim()

    /** build/qa-pdf is also the input of qa/pdf-verifier. */
    @Test fun everyDocumentIsWrittenWithItsPagesAndEmbeddedFonts() {
        val output = File("build/qa-pdf").apply { deleteRecursively(); mkdirs() }
        PdfDocuments(logo.asPdfImage()).all.forEach { (name, render) ->
            DesktopPdfPageSink(TestFonts.bundled).use { sink ->
                val built = render(sink)
                sink.writeTo(File(output, "$name.pdf")).read { pdf ->
                    assertEquals(name, built.pageCount, pdf.numberOfPages)
                    pdf.pages.forEach { page ->
                        assertEquals(842f, page.mediaBox.height)
                        page.resources.fontNames.forEach { font ->
                            val type0 = page.resources.getFont(font) as PDType0Font
                            assertTrue("$name $font", type0.isEmbedded && type0.name.matches(Regex("[A-Z]{6}\\+.*")))
                        }
                    }
                }
            }
        }
        assertEquals(PdfDocuments(logo.asPdfImage()).all.keys, output.list()!!.map { it.removeSuffix(".pdf") }.toSet())
    }

    @Test fun arabicWordsNumbersAndBracketsCanBeCopied() {
        val style = PdfTextStyle(10f)
        val file = page { canvas ->
            text(canvas, "التاريخ والرصيد (بكر ممتاز) ثم [أول] و«ثان»", 40f, 40f, 400f, style, BLACK)
            text(canvas, "المبلغ \u2066-₪ ٢٥٫٠٠\u2069", 40f, 80f, 400f, style, BLACK)
            text(canvas, "محفظة إلكترونية للدفع WALLET (KG) في المتجر", 40f, 120f, 400f, style, BLACK)
        }
        val lines = file.text().lines().map { it.trim() }
        assertEquals("التاريخ والرصيد (بكر ممتاز) ثم [أول] و«ثان»", lines[0])
        assertTrue(lines[1], lines[1].startsWith("المبلغ") && "٢٥٫٠٠" in lines[1] && "-" in lines[1])
        assertEquals("محفظة إلكترونية للدفع WALLET (KG) في المتجر", lines[2])
    }

    @Test fun charactersOutsideTheBundledFontComeFromASystemFont() {
        val text = "Привет שלום"
        val style = PdfTextStyle(12f)
        assertEquals(text, page { text(it, text, 40f, 40f, 300f, style, BLACK) }.text().let { copied ->
            if (copied.startsWith("Привет")) copied else copied.split(" ").reversed().joinToString(" ")
        })
        page { text(it, text, 40f, 40f, 300f, style, BLACK) }.read { pdf ->
            assertTrue(pdf.getPage(0).resources.fontNames.count() >= 1)
            assertFalse(pdf.getPage(0).resources.fontNames.any { pdf.getPage(0).resources.getFont(it).name.contains("IBMPlex") })
        }
    }

    @Test fun aCharacterThatNoFontHasStillGivesAFile() {
        val file = page(TestFonts.without(File("missing.ttf"))) { text(it, "أ שלום 😀 ب", 40f, 40f, 300f, PdfTextStyle(12f), BLACK) }
        assertEquals(1, file.read { it.numberOfPages })
        assertTrue(file.text().contains("أ") && file.text().contains("ب"))
    }

    @Test fun alignmentAndRotationPutTheInkWhereItBelongs() {
        fun inkOf(alignment: PdfAlignment) = page { text(it, "نص", 100f, 100f, 200f, PdfTextStyle(12f), BLACK, alignment) }.read(::inkBox)
        assertTrue(inkOf(PdfAlignment.START).let { it.last in 296..300 && it.first > 270 })
        assertTrue(inkOf(PdfAlignment.END).let { it.first in 99..103 && it.last < 130 })
        assertTrue(inkOf(PdfAlignment.CENTER).let { (it.first + it.last) / 2 in 196..204 })
        // A quarter turn clockwise around (300, 400) takes the bar from the right of the point to below it.
        val turned = page { canvas -> canvas.rotated(90f, 300f, 400f) { it.drawRect(320f, 395f, 380f, 405f, PdfPaint.fill(BLACK)) } }
            .read { PDFRenderer(it).renderImage(0) }
        assertNotEquals(-1, turned.getRGB(300, 450))
        assertEquals(-1, turned.getRGB(350, 400))
    }

    private fun inkBox(pdf: PDDocument): IntRange {
        val image = PDFRenderer(pdf).renderImage(0)
        val dark = (0 until image.width).filter { x -> (0 until image.height).any { y -> image.getRGB(x, y) and 0xFF < 128 } }
        return dark.first()..dark.last()
    }

    @Test fun aFailedWriteLeavesTheOldFileAndNoPart() {
        val target = File(folder.root, "taken.pdf").apply { mkdirs(); File(this, "inside").writeText("x") }
        DesktopPdfPageSink(TestFonts.bundled).use { sink ->
            sink.beginPage(1, 595, 842)
            sink.endPage()
            assertThrows(java.io.IOException::class.java) { sink.writeTo(target) }
        }
        assertEquals(listOf("taken.pdf"), folder.root.list()!!.toList())
        assertEquals("x", File(target, "inside").readText())
    }

    private companion object { const val BLACK = 0xFF000000.toInt() }
}
