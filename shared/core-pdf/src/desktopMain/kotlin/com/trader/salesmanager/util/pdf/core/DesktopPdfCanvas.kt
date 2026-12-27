package com.trader.salesmanager.util.pdf.core

import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDResources
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState

/** Writes the content of one page. The page is flipped once, so y grows downwards as in the layout engine. */
internal class DesktopPdfCanvas(
    private val document: PDDocument,
    val width: Int,
    val height: Int,
    private val embedded: (PdfFace) -> EmbeddedFont
) : PdfCanvas {
    val resources = PDResources()
    private val out = StringBuilder("1 0 0 -1 0 $height cm\n")

    fun content() = out.toString()

    private fun put(operators: String) { out.append(operators).append('\n') }
    private fun n(value: Float) = String.format(Locale.ROOT, "%.3f", value)
    private fun n(vararg values: Float) = values.joinToString(" ") { n(it) }

    private fun color(argb: Int, operator: String) {
        val alpha = argb ushr 24
        if (alpha < 255) {
            val state = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = alpha / 255f; strokingAlphaConstant = alpha / 255f }
            put("/${resources.add(state).name} gs")
        }
        put("${n((argb shr 16 and 255) / 255f, (argb shr 8 and 255) / 255f, (argb and 255) / 255f)} $operator")
    }

    private fun shape(paint: PdfPaint, path: () -> Unit) {
        if (paint.color ushr 24 == 0) return
        val stroke = paint.strokeWidth
        put("q")
        color(paint.color, if (stroke == null) "rg" else "RG")
        if (stroke != null) put("${n(stroke)} w")
        path()
        put(if (stroke == null) "f" else "S")
        put("Q")
    }

    override fun drawColor(color: Int) = drawRect(0f, 0f, width.toFloat(), height.toFloat(), PdfPaint.fill(color))

    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: PdfPaint) =
        shape(paint) { put("${n(left, top, right - left, bottom - top)} re") }

    override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: PdfPaint) {
        if (right > left && bottom > top) shape(paint) { roundPath(left, top, right, bottom, radius) }
    }

    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: PdfPaint) =
        shape(paint) { roundPath(cx - radius, cy - radius, cx + radius, cy + radius, radius) }

    override fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, paint: PdfPaint) =
        shape(paint) { put("${n(x1, y1)} m ${n(x2, y2)} l") }

    private fun roundPath(l: Float, t: Float, r: Float, b: Float, radius: Float) {
        val q = minOf(radius, (r - l) / 2, (b - t) / 2)
        val k = q * (1 - 0.5522848f) // distance of the curve's control points from the corner
        put("${n(l + q, t)} m ${n(r - q, t)} l ${n(r - k, t, r, t + k, r, t + q)} c")
        put("${n(r, b - q)} l ${n(r, b - k, r - k, b, r - q, b)} c")
        put("${n(l + q, b)} l ${n(l + k, b, l, b - k, l, b - q)} c")
        put("${n(l, t + q)} l ${n(l, t + k, l + k, t, l + q, t)} c h")
    }

    override fun drawCircleImage(image: PdfImage, cx: Float, cy: Float, radius: Float, clipRadius: Float) {
        val side = min(image.width, image.height)
        val square = image.buffered.getSubimage((image.width - side) / 2, (image.height - side) / 2, side, side)
        val name = resources.add(LosslessFactory.createFromImage(document, square)).name
        put("q")
        roundPath(cx - clipRadius, cy - clipRadius, cx + clipRadius, cy + clipRadius, clipRadius)
        put("W n ${n(radius * 2)} 0 0 ${n(-radius * 2)} ${n(cx - radius, cy + radius)} cm /$name Do Q")
    }

    override fun rotated(degrees: Float, px: Float, py: Float, draw: (PdfCanvas) -> Unit) {
        val angle = Math.toRadians(degrees.toDouble())
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        put("q ${String.format(Locale.ROOT, "%.6f %.6f %.6f %.6f", c, s, -s, c)} ${n(px - c * px + s * py, py - s * px - c * py)} cm")
        draw(this)
        put("Q")
    }

    override fun drawText(layout: PdfTextLayout, left: Float, top: Float) {
        layout as DesktopPdfTextLayout
        if (layout.color ushr 24 == 0) return
        for (line in layout.lines) {
            if (line.glyphs.isEmpty()) continue
            put("q")
            color(layout.color, "rg")
            put("BT")
            drawLine(line, left + line.left, top + line.baseline, layout.style.size)
            put("ET Q")
        }
    }

    private fun drawLine(line: PdfLine, left: Float, baseline: Float, size: Float) {
        var current: EmbeddedFont? = null
        fun font(face: PdfFace): EmbeddedFont = embedded(face).also {
            if (it !== current) put("/${resources.add(it.font).name} ${n(size)} Tf")
            current = it
        }
        fun show(font: EmbeddedFont, glyph: Int, x: Float, y: Float) {
            font.use(glyph)
            put("1 0 0 -1 ${n(x, y)} Tm <${"%04X".format(glyph)}> Tj")
        }
        fun behind(text: String, draw: () -> Unit) {
            put("/Span <</ActualText <FEFF${hex(text)}>>> BDC")
            draw()
            put("EMC")
        }

        var i = 0
        while (i < line.glyphs.size) {
            val first = line.glyphs[i]
            var end = i + 1
            while (end < line.glyphs.size && line.glyphs[end].from == first.from) end++
            val font = font(first.face)
            val text = seen(line.text.substring(first.from, first.to), first.rtl)
            if (first.id == DesktopPdfTextMeasurer.NO_GLYPH) {
                // Without the marks, copied numbers and minus signs come out in the wrong order.
                font.means(font.face.spaceGlyph, " ")
                behind(text) { show(font, font.face.spaceGlyph, left + first.x, baseline) }
            } else {
                val draw = { for (g in i until end) line.glyphs[g].let { show(font, it.id, left + it.x, baseline + it.y) } }
                // A glyph can stand for one text in the whole file; other uses carry their text themselves.
                if (end == i + 1 && font.means(first.id, text)) draw() else behind(text, draw)
            }
            i = end
        }
        // Keeps the texts of neighbouring cells apart when they are copied.
        val font = font(line.glyphs.last().face)
        font.means(font.face.spaceGlyph, " ")
        show(font, font.face.spaceGlyph, left + line.width, baseline)
    }

    /** Readers turn right-to-left text around themselves, so paired characters are stored as they look on the page. */
    private fun seen(text: String, rtl: Boolean): String {
        if (!rtl || text.length != 1) return text
        val pair = PAIRS.indexOf(text[0])
        return if (pair < 0) text else PAIRS[pair xor 1].toString()
    }

    private companion object {
        /** Each character next to its mirror image. The last pair opens and closes an isolated stretch. */
        const val PAIRS = "()[]{}<>«»‹›\u2066\u2069"
    }
}
