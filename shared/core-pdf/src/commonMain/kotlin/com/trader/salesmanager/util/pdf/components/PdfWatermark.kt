package com.trader.salesmanager.util.pdf.components

import com.trader.salesmanager.util.pdf.core.PdfAlignment
import com.trader.salesmanager.util.pdf.core.PdfCanvas
import com.trader.salesmanager.util.pdf.core.PdfDocumentBuilder
import com.trader.salesmanager.util.pdf.design.PdfSpacing
import com.trader.salesmanager.util.pdf.design.PdfTextStyle

/** Optional faint diagonal watermark (e.g. "نسخة" / "مسودة"). */
object PdfWatermark {
    fun draw(canvas: PdfCanvas, text: String, builder: PdfDocumentBuilder) {
        val width = PdfSpacing.PAGE_WIDTH * 0.9f
        val layout = builder.text.layout(text, width, PdfTextStyle(72f, bold = true), builder.palette.watermark,
            PdfAlignment.CENTER, 1)
        canvas.rotated(-30f, PdfSpacing.PAGE_WIDTH / 2f, PdfSpacing.PAGE_HEIGHT / 2f) {
            builder.text.draw(it, layout, (PdfSpacing.PAGE_WIDTH - width) / 2f, PdfSpacing.PAGE_HEIGHT / 2f - layout.height / 2f)
        }
    }
}
