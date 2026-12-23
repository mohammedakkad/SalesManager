package com.trader.salesmanager.util.pdf.core

import com.trader.salesmanager.util.pdf.design.PdfTextStyle

/** Paragraph alignment in reading order: START is the right side, because every document is right-to-left. */
enum class PdfAlignment { START, CENTER, END }

/** Text that was measured once and can be drawn by the canvas of the same sink. */
interface PdfTextLayout {
    val height: Int
}

/**
 * The platform's text engine. Paragraphs are right-to-left; numbers, dates and identifiers arrive
 * pre-isolated from AppNumberFormat. Text beyond [layout]'s maxLines ends with an ellipsis.
 */
interface PdfTextMeasurer {
    fun layout(text: String, width: Float, style: PdfTextStyle, color: Int, alignment: PdfAlignment, maxLines: Int): PdfTextLayout

    /** Width of [text] on one line. */
    fun width(text: String, style: PdfTextStyle): Float
}

/** Text helpers of the components: measure once with [layout], then [draw] that same layout. */
class PdfText(private val measurer: PdfTextMeasurer) {
    fun layout(
        text: String,
        width: Float,
        style: PdfTextStyle,
        color: Int,
        alignment: PdfAlignment = PdfAlignment.START,
        maxLines: Int = Int.MAX_VALUE
    ): PdfTextLayout = measurer.layout(text, width, style, color, alignment, maxLines)

    fun draw(canvas: PdfCanvas, layout: PdfTextLayout, left: Float, top: Float) = canvas.drawText(layout, left, top)

    /** Lays out and draws in one call; returns the drawn height. */
    fun text(
        canvas: PdfCanvas,
        text: String,
        left: Float,
        top: Float,
        width: Float,
        style: PdfTextStyle,
        color: Int,
        alignment: PdfAlignment = PdfAlignment.START,
        maxLines: Int = Int.MAX_VALUE
    ): Float {
        val layout = layout(text, width, style, color, alignment, maxLines)
        draw(canvas, layout, left, top)
        return layout.height.toFloat()
    }

    fun height(text: String, width: Float, style: PdfTextStyle, maxLines: Int = Int.MAX_VALUE): Float =
        layout(text, width, style, 0, maxLines = maxLines).height.toFloat()

    fun width(text: String, style: PdfTextStyle): Float = measurer.width(text, style)
}
