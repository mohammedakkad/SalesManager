package com.trader.salesmanager.util.pdf.core

import android.graphics.Typeface

/**
 * The fonts of every document, installed once by the app (bundled IBM Plex Sans Arabic).
 * Using the bundled font makes PDF output identical on every device. If [install] has not
 * run (e.g. a plain JVM test), the system sans-serif is used so generation never fails.
 */
object PdfFonts {
    @Volatile private var regularFont: Typeface? = null
    @Volatile private var boldFont: Typeface? = null

    val isInstalled: Boolean get() = regularFont != null && boldFont != null

    @Synchronized
    fun install(regular: Typeface?, bold: Typeface?) {
        regularFont = regular
        boldFont = bold
    }

    fun typeface(bold: Boolean): Typeface =
        (if (bold) boldFont else regularFont)
            ?: Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
}
