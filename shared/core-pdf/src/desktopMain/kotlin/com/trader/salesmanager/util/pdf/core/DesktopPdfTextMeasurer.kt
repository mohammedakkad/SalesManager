package com.trader.salesmanager.util.pdf.core

import com.trader.salesmanager.util.pdf.design.PdfTextStyle
import java.awt.Font
import java.text.Bidi
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A glyph in visual order. Its cluster is the characters [from] until [to] of the line. */
internal class PdfGlyph(val face: PdfFace, val id: Int, val x: Float, val y: Float, val from: Int, val to: Int, val rtl: Boolean)

/** One drawn line; [left] is its distance from the left side of the text box. */
internal class PdfLine(val text: String, val glyphs: List<PdfGlyph>, val width: Float, val left: Float, val baseline: Int)

internal class DesktopPdfTextLayout(val lines: List<PdfLine>, override val height: Int, val style: PdfTextStyle, val color: Int) : PdfTextLayout

/** Shapes with Java (HarfBuzz) and lays out by the rules of Android's StaticLayout. */
internal class DesktopPdfTextMeasurer(val fonts: DesktopPdfFonts) : PdfTextMeasurer {
    private class Shaped(val glyphs: List<PdfGlyph>, val width: Float, val advances: FloatArray)
    private class Row(val text: String, val levels: ByteArray)

    override fun width(text: String, style: PdfTextStyle): Float {
        // Like Paint.measureText: the first strong letter gives the direction, and the result is a whole number.
        val bidi = Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        return shape(text, levels(bidi, text.length), style).let { ceil(it.width) }
    }

    override fun layout(
        text: String, width: Float, style: PdfTextStyle, color: Int, alignment: PdfAlignment, maxLines: Int
    ): PdfTextLayout {
        val box = width.toInt().coerceAtLeast(1)
        val rows = rows(text, box.toFloat(), style, maxLines)
        // Whole points above and below the baseline, and extra spacing after every line but the last.
        val metrics = fonts.face(style.bold).at(METRIC_SIZE).getLineMetrics("", PdfFace.CONTEXT)
        val ascent = (metrics.ascent * style.size / METRIC_SIZE).roundToInt()
        val descent = (metrics.descent * style.size / METRIC_SIZE).roundToInt()
        val spacing = ((ascent + descent) * (style.lineSpacing - 1) + 0.5).toInt()
        val lines = rows.mapIndexed { index, row ->
            val shaped = shape(row.text, row.levels, style)
            val right = when (alignment) {
                PdfAlignment.START -> box
                PdfAlignment.END -> shaped.width.toInt()
                PdfAlignment.CENTER -> (box + (shaped.width.toInt() + 1) / 2 * 2) / 2
            }
            PdfLine(row.text, shaped.glyphs, shaped.width, right - shaped.width, index * (ascent + descent + spacing) + ascent)
        }
        // An empty last line that maxLines cut off still counts as "another line follows".
        val spaced = if (lines.size == maxLines && text.count { it == '\n' } == maxLines && text.endsWith('\n')) lines.size else lines.size - 1
        return DesktopPdfTextLayout(lines, lines.size * (ascent + descent) + spaced * spacing, style, color)
    }

    private fun rows(text: String, width: Float, style: PdfTextStyle, maxLines: Int): List<Row> {
        val rows = mutableListOf<Row>()
        val paragraphs = text.replace('\t', ' ').split('\n')
        val lastWithText = if (paragraphs.last().isEmpty()) paragraphs.lastIndex - 1 else paragraphs.lastIndex
        paragraphs.forEachIndexed { number, paragraph ->
            if (rows.size == maxLines) return rows
            if (paragraph.isEmpty()) {
                val more = rows.size + 1 == maxLines && number < lastWithText
                rows += Row(if (more) ELLIPSIS else "", byteArrayOf(1))
                return@forEachIndexed
            }
            val bidi = Bidi(paragraph, Bidi.DIRECTION_RIGHT_TO_LEFT)
            val advances = shape(paragraph, levels(bidi, paragraph.length), style).advances
            var start = 0
            for (end in AndroidLineBreaker.lineEnds(paragraph, advances, width)) {
                if (rows.size + 1 == maxLines && (end < paragraph.length || number < lastWithText)) {
                    rows += shortened(paragraph, bidi, advances, start, width, style)
                    return rows
                }
                val line = bidi.createLineBidi(start, end)
                val visible = AndroidLineBreaker.visibleEnd(paragraph, start, end) - start
                rows += Row(paragraph.substring(start, start + visible), levels(line, visible))
                start = end
            }
        }
        return rows
    }

    /** The last allowed line: as much of the paragraph as fits before the ellipsis. */
    private fun shortened(text: String, bidi: Bidi, advances: FloatArray, start: Int, width: Float, style: PdfTextStyle): Row {
        val available = width - width(ELLIPSIS, style)
        var end = start
        var sum = 0f
        while (end < text.length && sum + advances[end] <= available) sum += advances[end++]
        // The ellipsis takes the place, and so the direction, of the first character that is left out.
        val levels = ByteArray(end - start + 1) { bidi.getLevelAt(minOf(start + it, text.length - 1)).toByte() }
        if (end == text.length) levels[levels.lastIndex] = 1
        return Row(text.substring(start, end) + ELLIPSIS, levels)
    }

    private fun levels(bidi: Bidi, length: Int) = ByteArray(length) { bidi.getLevelAt(it).toByte() }

    private class Run(val face: PdfFace, val start: Int, val end: Int, val level: Byte)

    private fun shape(text: String, levels: ByteArray, style: PdfTextStyle): Shaped {
        val advances = FloatArray(text.length)
        if (text.isEmpty()) return Shaped(emptyList(), 0f, advances)
        val runs = runs(text, levels, style.bold)
        val order = runs.toTypedArray<Any>()
        Bidi.reorderVisually(ByteArray(runs.size) { runs[it].level }, 0, order, 0, runs.size)
        val chars = text.toCharArray()
        val glyphs = mutableListOf<PdfGlyph>()
        var x = 0f
        for (run in order) {
            run as Run
            val rtl = run.level % 2 == 1
            val font = run.face.at(style.size)
            val vector = font.layoutGlyphVector(
                PdfFace.CONTEXT, chars, run.start, run.end, if (rtl) Font.LAYOUT_RIGHT_TO_LEFT else Font.LAYOUT_LEFT_TO_RIGHT)
            val clusters = IntArray(vector.numGlyphs) { run.start + vector.getGlyphCharIndex(it) }
            val starts = clusters.distinct().sorted()
            val runWidth = vector.getGlyphPosition(vector.numGlyphs).x.toFloat()
            // Java gives the place of a glyph, not its advance. Accents have no width of their own, and kerning moves a
            // right-to-left letter together with its advance, so there the right edge is the reliable one.
            val base = (0 until vector.numGlyphs).filter { vector.getGlyphCode(it) < INVISIBLE && nominalAdvance(run.face, vector.getGlyphCode(it)) > 0f }
            var edge = 0f
            base.forEachIndexed { index, g ->
                val next = when {
                    index == base.lastIndex -> runWidth
                    rtl -> vector.getGlyphPosition(g).x.toFloat() + nominalAdvance(run.face, vector.getGlyphCode(g)) * style.size / METRIC_SIZE
                    else -> vector.getGlyphPosition(base[index + 1]).x.toFloat()
                }
                advances[clusters[g]] += next - edge
                edge = next
            }
            for (g in 0 until vector.numGlyphs) {
                val id = vector.getGlyphCode(g)
                // Isolate marks stay in the line without a glyph of their own; the file needs them for copying.
                val mark = text[clusters[g]] in ISOLATES
                if (id >= INVISIBLE && !mark) continue
                val position = vector.getGlyphPosition(g)
                val end = starts.getOrNull(starts.binarySearch(clusters[g]) + 1) ?: run.end
                glyphs += PdfGlyph(run.face, if (mark) NO_GLYPH else id, x + position.x.toFloat(), position.y.toFloat(), clusters[g], end, rtl)
            }
            x += runWidth
        }
        return Shaped(glyphs, x, advances)
    }

    /**
     * Stretches of one direction and one font. Marks and joiners stay with the letter before them. Words and spaces
     * are separate, as on Android, so there is no kerning between them.
     */
    private fun runs(text: String, levels: ByteArray, bold: Boolean): List<Run> {
        val runs = mutableListOf<Run>()
        var face: PdfFace? = null
        var start = 0
        var i = 0
        while (i < text.length) {
            val codePoint = text.codePointAt(i)
            val follows = Character.getType(codePoint).toByte() in FOLLOWERS || codePoint == ' '.code
            val wanted = if (follows) face ?: fonts.face(bold) else fonts.faceFor(codePoint, bold)
            if (i > start && (wanted !== face || levels[i] != levels[i - 1] || text[i] == ' ' || text[i - 1] == ' ')) {
                runs += Run(face!!, start, i, levels[start])
                start = i
            }
            face = wanted
            i += Character.charCount(codePoint)
        }
        runs += Run(face!!, start, text.length, levels[start])
        return runs
    }

    private val nominal = HashMap<Pair<PdfFace, Int>, Float>()
    private fun nominalAdvance(face: PdfFace, glyph: Int): Float = nominal.getOrPut(face to glyph) {
        face.at(METRIC_SIZE).createGlyphVector(PdfFace.CONTEXT, intArrayOf(glyph)).getGlyphPosition(1).x.toFloat()
    }

    internal companion object {
        const val NO_GLYPH = -1
        val ISOLATES = '\u2066'..'\u2069'
        private const val INVISIBLE = 0xFFFE
        private const val METRIC_SIZE = 1000f
        private const val ELLIPSIS = "…"
        private val FOLLOWERS = setOf(Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.FORMAT)
    }
}
