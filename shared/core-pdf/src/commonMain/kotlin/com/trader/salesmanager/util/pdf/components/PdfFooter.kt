package com.trader.salesmanager.util.pdf.components

import com.trader.salesmanager.util.pdf.core.PdfAlignment
import com.trader.salesmanager.util.pdf.core.PdfCanvas
import com.trader.salesmanager.util.pdf.core.PdfDocumentBuilder
import com.trader.salesmanager.util.pdf.core.PdfPaint
import com.trader.salesmanager.util.pdf.design.PdfSpacing
import com.trader.salesmanager.util.pdf.design.PdfTypeScale

/** Consistent footer: store name and "printed at · page X of Y". */
class PdfFooter(private val builder: PdfDocumentBuilder) {
    fun draw(canvas: PdfCanvas, page: Int, total: Int) {
        val palette = builder.palette
        val top = PdfSpacing.PAGE_HEIGHT - PdfSpacing.FOOTER_HEIGHT
        canvas.drawLine(PdfSpacing.MARGIN, top, PdfSpacing.PAGE_WIDTH - PdfSpacing.MARGIN, top,
            PdfPaint.stroke(palette.divider, 0.75f))
        val half = PdfSpacing.CONTENT_WIDTH / 2f
        val textTop = top + PdfSpacing.MD - 2f
        builder.text.text(canvas, builder.header.storeName, PdfSpacing.MARGIN + half, textTop, half,
            PdfTypeScale.caption.copy(bold = true), palette.textMuted, maxLines = 1)
        builder.text.text(canvas, builder.header.pageInfo(page, total), PdfSpacing.MARGIN, textTop, half, PdfTypeScale.caption, palette.textMuted,
            PdfAlignment.END, maxLines = 1)
    }
}
