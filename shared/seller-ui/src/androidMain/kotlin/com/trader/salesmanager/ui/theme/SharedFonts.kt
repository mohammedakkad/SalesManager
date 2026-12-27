package com.trader.salesmanager.ui.theme

import android.content.Context
import android.graphics.Typeface

/** The theme's fonts as Android typefaces, for drawing outside Compose (PDF). Compose resources are assets. */
object SharedFonts {
    private const val FOLDER = "composeResources/com.trader.salesmanager.sharedui.resources/font"

    fun regular(context: Context): Typeface = load(context, "ibm_plex_sans_arabic_regular")
    fun bold(context: Context): Typeface = load(context, "ibm_plex_sans_arabic_bold")

    private fun load(context: Context, name: String) = Typeface.createFromAsset(context.assets, "$FOLDER/$name.ttf")
}
