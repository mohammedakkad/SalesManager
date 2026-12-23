package com.trader.salesmanager.util.pdf.core

/** A color (ARGB) that fills a shape, or outlines it when [strokeWidth] is set. */
data class PdfPaint(val color: Int, val strokeWidth: Float? = null) {
    companion object {
        fun fill(color: Int) = PdfPaint(color)
        fun stroke(color: Int, width: Float = 0.75f) = PdfPaint(color, width)
    }
}

/** A picture that the platform's canvas can draw. */
interface PdfImage {
    val width: Int
    val height: Int
}

/** What the layout engine needs from a page. Units are points and y grows downwards. */
interface PdfCanvas {
    /** Fills the whole page. */
    fun drawColor(color: Int)
    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: PdfPaint)
    fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: PdfPaint)
    fun drawCircle(cx: Float, cy: Float, radius: Float, paint: PdfPaint)
    fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, paint: PdfPaint)

    /** Center-crops [image] into the square around the circle and clips it to [clipRadius]. */
    fun drawCircleImage(image: PdfImage, cx: Float, cy: Float, radius: Float, clipRadius: Float)

    /** Draws a layout made by the measurer of the same sink. */
    fun drawText(layout: PdfTextLayout, left: Float, top: Float)

    /** Runs [draw] with the page turned by [degrees] (clockwise) around a point. */
    fun rotated(degrees: Float, px: Float, py: Float, draw: (PdfCanvas) -> Unit)
}

/** Keeps the drawing calls of a page until the number of pages is known. */
internal class PdfRecording : PdfCanvas {
    private val calls = mutableListOf<(PdfCanvas) -> Unit>()

    fun replay(target: PdfCanvas) = calls.forEach { it(target) }

    override fun drawColor(color: Int) { calls += { it.drawColor(color) } }
    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: PdfPaint) {
        calls += { it.drawRect(left, top, right, bottom, paint) }
    }
    override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: PdfPaint) {
        calls += { it.drawRoundRect(left, top, right, bottom, radius, paint) }
    }
    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: PdfPaint) {
        calls += { it.drawCircle(cx, cy, radius, paint) }
    }
    override fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, paint: PdfPaint) {
        calls += { it.drawLine(x1, y1, x2, y2, paint) }
    }
    override fun drawCircleImage(image: PdfImage, cx: Float, cy: Float, radius: Float, clipRadius: Float) {
        calls += { it.drawCircleImage(image, cx, cy, radius, clipRadius) }
    }
    override fun drawText(layout: PdfTextLayout, left: Float, top: Float) { calls += { it.drawText(layout, left, top) } }
    override fun rotated(degrees: Float, px: Float, py: Float, draw: (PdfCanvas) -> Unit) {
        calls += { it.rotated(degrees, px, py, draw) }
    }
}
