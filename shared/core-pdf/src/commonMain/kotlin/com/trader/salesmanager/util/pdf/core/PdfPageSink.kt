package com.trader.salesmanager.util.pdf.core

/** Destination for finished pages: a real PDF file in the apps, bitmaps in previews and tests. */
interface PdfPageSink {
    /** Measures text with the fonts that this sink draws. */
    val measurer: PdfTextMeasurer

    fun beginPage(pageNumber: Int, width: Int, height: Int): PdfCanvas
    fun endPage()
}
