package com.trader.salesmanager.util.pdf.core

import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.font.TextAttribute
import java.io.ByteArrayInputStream
import java.io.File
import org.apache.fontbox.ttf.TTFParser
import org.apache.pdfbox.io.RandomAccessReadBuffer

/** A font file: Java shapes with it and PDFBox embeds the glyphs that were used. */
internal class PdfFace(val bytes: ByteArray) {
    private val font: Font = Font.createFont(Font.TRUETYPE_FONT, ByteArrayInputStream(bytes))
        // Android applies both by default, Java only on request.
        .deriveFont(mapOf(TextAttribute.KERNING to TextAttribute.KERNING_ON, TextAttribute.LIGATURES to TextAttribute.LIGATURES_ON))
    private val sizes = HashMap<Float, Font>()

    @Synchronized
    fun at(size: Float): Font = sizes.getOrPut(size) { font.deriveFont(size) }

    fun covers(codePoint: Int) = font.canDisplay(codePoint)

    /** Glyph without shaping, used for the invisible spaces of [DesktopPdfPageSink]. */
    val spaceGlyph: Int by lazy { font.createGlyphVector(CONTEXT, " ").getGlyphCode(0) }

    companion object {
        /** Unhinted, fractional positions: a PDF has no pixels. */
        val CONTEXT = FontRenderContext(null, true, true)
    }
}

/**
 * The fonts of the desktop documents: the bundled ones, and system fonts for the characters that they lack
 * (Hebrew, Cyrillic, emoji, ...), as Android does. Create it once; reading the fonts is the slow part.
 */
class DesktopPdfFonts(regular: ByteArray, bold: ByteArray, private val fallbackFiles: (bold: Boolean) -> List<File> = ::systemFonts) {
    private val regularFace = PdfFace(regular)
    private val boldFace = PdfFace(bold)
    private val fallbacks = HashMap<String, PdfFace?>()
    private val chosen = HashMap<Pair<Int, Boolean>, PdfFace>()

    internal fun face(bold: Boolean) = if (bold) boldFace else regularFace

    /** The first font that has the character; the bundled font draws its "missing" box when none does. */
    @Synchronized
    internal fun faceFor(codePoint: Int, bold: Boolean): PdfFace = face(bold).let { bundled ->
        if (bundled.covers(codePoint)) bundled
        else chosen.getOrPut(codePoint to bold) {
            fallbackFiles(bold).firstNotNullOfOrNull { file -> fallback(file)?.takeIf { it.covers(codePoint) } } ?: bundled
        }
    }

    /** Null for a file that is absent, unreadable, or has no outlines that a PDF can embed (bitmap emoji). */
    private fun fallback(file: File): PdfFace? = fallbacks.getOrPut(file.path) {
        if (!file.isFile) null
        else runCatching {
            val bytes = file.readBytes()
            val hasOutlines = TTFParser().parse(RandomAccessReadBuffer(bytes)).use { "glyf" in it.tableMap && it.oS2Windows.let(::mayEmbed) }
            if (hasOutlines) PdfFace(bytes) else null
        }.getOrNull()
    }
}

/** Fonts forbid embedding or subsetting with bits of OS/2 fsType; PDFBox refuses such fonts too. */
private fun mayEmbed(os2: org.apache.fontbox.ttf.OS2WindowsMetricsTable?): Boolean {
    val type = os2?.fsType?.toInt() ?: return true
    return type and 0xF != 0x2 && type and 0x100 == 0 && type and 0x200 == 0
}

private fun systemFonts(bold: Boolean): List<File> {
    val windows = File(System.getenv("SystemRoot") ?: "C:\\Windows", "Fonts")
    val linux = File("/usr/share/fonts/truetype/dejavu") // development machines and CI
    val boldFirst = if (bold) listOf(File(windows, "segoeuib.ttf"), File(windows, "arialbd.ttf"), File(linux, "DejaVuSans-Bold.ttf")) else emptyList()
    return boldFirst + listOf("segoeui.ttf", "arial.ttf", "seguisym.ttf", "seguiemj.ttf").map { File(windows, it) } + File(linux, "DejaVuSans.ttf")
}
