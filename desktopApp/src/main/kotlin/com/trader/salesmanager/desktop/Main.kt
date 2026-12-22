package com.trader.salesmanager.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import org.jetbrains.skia.Image

const val APP_TITLE = "مدير المبيعات"

fun main() = application {
    val iconBytes = checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")).use { it.readBytes() }
    val icon = BitmapPainter(Image.makeFromEncoded(iconBytes).toComposeImageBitmap())
    Window(onCloseRequest = ::exitApplication, title = APP_TITLE, icon = icon) {
        AppRoot()
    }
}
