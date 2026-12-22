package com.trader.salesmanager.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.trader.core.data.local.db.openDesktopDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image

const val APP_TITLE = "مدير المبيعات"

fun main() {
    // Creates the database on first run; Room opens the file only when it is first queried.
    val database = openDesktopDatabase()
    runBlocking { database.paymentMethodDao().getAllPaymentMethods().first() }
    try {
        runWindow()
    } finally {
        database.close()
    }
}

private fun runWindow() = application(exitProcessOnExit = false) {
    val iconBytes = checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")).use { it.readBytes() }
    val icon = BitmapPainter(Image.makeFromEncoded(iconBytes).toComposeImageBitmap())
    Window(onCloseRequest = ::exitApplication, title = APP_TITLE, icon = icon) {
        AppRoot()
    }
}
