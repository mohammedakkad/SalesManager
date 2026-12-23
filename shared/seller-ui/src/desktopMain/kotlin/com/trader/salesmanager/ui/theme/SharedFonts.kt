package com.trader.salesmanager.ui.theme

/** The theme's font files, for drawing outside Compose (PDF). Compose resources are on the class path. */
object SharedFonts {
    private const val FOLDER = "composeResources/com.trader.salesmanager.sharedui.resources/font"

    fun regular(): ByteArray = load("ibm_plex_sans_arabic_regular")
    fun bold(): ByteArray = load("ibm_plex_sans_arabic_bold")

    private fun load(name: String) =
        checkNotNull(SharedFonts::class.java.classLoader.getResourceAsStream("$FOLDER/$name.ttf")) { "Missing font $name" }.use { it.readBytes() }
}
