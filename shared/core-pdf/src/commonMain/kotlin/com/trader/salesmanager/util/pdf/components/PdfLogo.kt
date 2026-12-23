package com.trader.salesmanager.util.pdf.components

import com.trader.salesmanager.util.pdf.core.PdfAlignment
import com.trader.salesmanager.util.pdf.core.PdfCanvas
import com.trader.salesmanager.util.pdf.core.PdfDocumentBuilder
import com.trader.salesmanager.util.pdf.core.PdfImage
import com.trader.salesmanager.util.pdf.core.PdfPaint
import com.trader.salesmanager.util.pdf.design.PdfTypeScale

/** Store logo in a circle (center-cropped), or the store's first letter when no logo is set. */
object PdfLogo {
    const val SIZE = 56f

    fun draw(canvas: PdfCanvas, builder: PdfDocumentBuilder, left: Float, top: Float, logo: PdfImage?, storeName: String) {
        val palette = builder.palette
        val radius = SIZE / 2f
        val cx = left + radius
        val cy = top + radius
        canvas.drawCircle(cx, cy, radius, PdfPaint.fill(palette.surface))
        if (logo != null && logo.width > 0 && logo.height > 0) {
            canvas.drawCircleImage(logo, cx, cy, radius, clipRadius = radius - 2f)
        } else {
            val initial = storeName.trim().firstOrNull()?.toString() ?: "م"
            val layout = builder.text.layout(initial, SIZE, PdfTypeScale.display, palette.brand, PdfAlignment.CENTER, 1)
            builder.text.draw(canvas, layout, left, cy - layout.height / 2f)
        }
        canvas.drawCircle(cx, cy, radius - 0.5f, PdfPaint.stroke(palette.border, 1f))
    }
}
