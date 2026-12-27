package com.trader.salesmanager.util.pdf.core

import android.content.Context
import androidx.startup.Initializer
import com.trader.salesmanager.ui.theme.SharedFonts

/** Loads the bundled PDF font at process start (app and instrumentation alike). */
class PdfFontsInitializer : Initializer<Unit> {
    override fun create(context: Context) = PdfFonts.install(context)
    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}

/** Installs the font that the screens use as well. A font that fails to load leaves the system font in place. */
fun PdfFonts.install(context: Context) {
    if (isInstalled) return
    val app = context.applicationContext ?: context
    install(runCatching { SharedFonts.regular(app) }.getOrNull(), runCatching { SharedFonts.bold(app) }.getOrNull())
}
