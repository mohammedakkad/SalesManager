package com.trader.salesmanager.util.pdf.core

import java.io.File

/** The font files that the apps ship; they belong to :shared:seller-ui, which this module does not depend on. */
object TestFonts {
    private fun bytes(name: String) = File("../seller-ui/src/commonMain/composeResources/font/ibm_plex_sans_arabic_$name.ttf").readBytes()

    val bundled: DesktopPdfFonts by lazy { DesktopPdfFonts(bytes("regular"), bytes("bold")) }
    fun without(vararg fallbacks: File) = DesktopPdfFonts(bytes("regular"), bytes("bold")) { fallbacks.toList() }
}
