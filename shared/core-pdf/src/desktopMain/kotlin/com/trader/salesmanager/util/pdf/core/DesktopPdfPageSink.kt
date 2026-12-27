package com.trader.salesmanager.util.pdf.core

import java.awt.image.BufferedImage
import java.io.Closeable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDResources
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.common.PDStream
import org.apache.pdfbox.pdmodel.font.PDType0Font

private class DesktopPdfImage(val image: BufferedImage) : PdfImage {
    override val width get() = image.width
    override val height get() = image.height
}

fun BufferedImage.asPdfImage(): PdfImage = DesktopPdfImage(this)
internal val PdfImage.buffered: BufferedImage get() = (this as DesktopPdfImage).image

/** Writes a PDF file with PDFBox. Text is stored as glyphs that Java shaped, with the characters behind them. */
class DesktopPdfPageSink(fonts: DesktopPdfFonts) : PdfPageSink, Closeable {
    override val measurer: PdfTextMeasurer = DesktopPdfTextMeasurer(fonts)
    private val document = PDDocument().apply { documentCatalog.language = "ar" }
    private val fontsInUse = LinkedHashMap<PdfFace, EmbeddedFont>()
    private var page: DesktopPdfCanvas? = null

    override fun beginPage(pageNumber: Int, width: Int, height: Int): PdfCanvas {
        check(page == null) { "endPage() was not called" }
        return DesktopPdfCanvas(document, width, height) { face -> fontsInUse.getOrPut(face) { EmbeddedFont(document, face) } }
            .also { page = it }
    }

    override fun endPage() {
        val canvas = checkNotNull(page)
        page = null
        document.addPage(PDPage(PDRectangle(canvas.width.toFloat(), canvas.height.toFloat())).apply {
            resources = canvas.resources
            setContents(compressed(document, canvas.content()))
        })
    }

    /** Replaces [file] only after the whole document was written. Call it once, after the last page. */
    fun writeTo(file: File): File {
        fontsInUse.values.forEach { it.finish(document) }
        val target = file.absoluteFile.toPath()
        val part = Files.createTempFile(target.parent, ".pdf-", ".part")
        try {
            Files.newOutputStream(part).use(document::save)
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(part)
        }
        return file
    }

    override fun close() = document.close()
}

private fun compressed(document: PDDocument, content: String) = PDStream(document).apply {
    createOutputStream(COSName.FLATE_DECODE).use { it.write(content.toByteArray(Charsets.US_ASCII)) }
}

internal fun hex(text: String) = text.map { "%04X".format(it.code) }.joinToString("")

/** The glyphs of one font that a document uses, and the characters that they stand for. */
internal class EmbeddedFont(document: PDDocument, val face: PdfFace) {
    val font: PDType0Font = PDType0Font.load(document, face.bytes.inputStream(), true)
    private val used = sortedSetOf<Int>()
    private val characters = sortedMapOf<Int, String>()

    fun use(glyph: Int) { used += glyph }

    /** False when the glyph already stands for other characters. */
    fun means(glyph: Int, text: String): Boolean = characters.getOrPut(glyph) { text } == text

    fun finish(document: PDDocument) {
        font.addGlyphsToSubset(used)
        font.subset()
        val map = buildString {
            append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CMapName /Glyphs def\n/CMapType 2 def\n")
            append("1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
            characters.entries.chunked(100).forEach { part ->
                append("${part.size} beginbfchar\n")
                part.forEach { (glyph, text) -> append("<%04X> <%s>\n".format(glyph, hex(text))) }
                append("endbfchar\n")
            }
            append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
        }
        font.cosObject.setItem(COSName.TO_UNICODE, compressed(document, map))
    }
}
