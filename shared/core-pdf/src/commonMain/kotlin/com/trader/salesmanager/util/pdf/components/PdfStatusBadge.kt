package com.trader.salesmanager.util.pdf.components

import com.trader.salesmanager.util.pdf.core.PdfAlignment
import com.trader.salesmanager.util.pdf.core.PdfCanvas
import com.trader.salesmanager.util.pdf.core.PdfDocumentBuilder
import com.trader.salesmanager.util.pdf.core.PdfPaint
import com.trader.salesmanager.util.pdf.design.PdfSpacing
import com.trader.salesmanager.util.pdf.design.PdfTypeScale

/** Pill-shaped status label (paid / on credit / returned). Always outlined so it survives grayscale printing. */
object PdfStatusBadge {
    const val HEIGHT = 16f

    fun label(tone: PdfBadgeTone): String = when (tone) {
        PdfBadgeTone.PAID -> "مدفوع"
        PdfBadgeTone.CREDIT -> "آجل"
        PdfBadgeTone.RETURNED -> "مُرتجع"
        PdfBadgeTone.PARTIAL -> "مرتجع جزئي"
        PdfBadgeTone.NEUTRAL -> ""
    }

    /** Draws the badge centered on [centerX]; returns its width. */
    fun draw(canvas: PdfCanvas, builder: PdfDocumentBuilder, text: String, tone: PdfBadgeTone, centerX: Float, top: Float): Float {
        val palette = builder.palette
        val (fg, bg) = when (tone) {
            PdfBadgeTone.PAID -> palette.success to palette.successContainer
            PdfBadgeTone.CREDIT -> palette.danger to palette.dangerContainer
            PdfBadgeTone.RETURNED, PdfBadgeTone.PARTIAL -> palette.warning to palette.warningContainer
            PdfBadgeTone.NEUTRAL -> palette.textSecondary to palette.surfaceAlt
        }
        val width = builder.text.width(text, PdfTypeScale.badge) + PdfSpacing.MD * 2
        val left = centerX - width / 2f
        canvas.drawRoundRect(left, top, left + width, top + HEIGHT, HEIGHT / 2f, PdfPaint.fill(bg))
        canvas.drawRoundRect(left, top, left + width, top + HEIGHT, HEIGHT / 2f, PdfPaint.stroke(fg, 0.75f))
        val layout = builder.text.layout(text, width, PdfTypeScale.badge, fg, PdfAlignment.CENTER, 1)
        builder.text.draw(canvas, layout, left, top + (HEIGHT - layout.height) / 2f)
        return width
    }
}
