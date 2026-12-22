package com.trader.salesmanager.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.trader.core.data.local.db.desktopDataDirectory
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.remote.DesktopFirebase
import com.trader.core.data.remote.DesktopFirebaseConfig
import java.io.File
import java.util.Properties
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image

const val APP_TITLE = "مدير المبيعات"

fun main() {
    startFirebaseIfConfigured()
    // Creates the database on first run; Room opens the file only when it is first queried.
    val database = openDesktopDatabase()
    runBlocking { database.paymentMethodDao().getAllPaymentMethods().first() }
    try {
        runWindow()
    } finally {
        database.close()
    }
}

/** A build without Firebase configuration runs on local data only (desktopApp/build.gradle.kts). */
private fun startFirebaseIfConfigured() {
    val resource = Thread.currentThread().contextClassLoader.getResourceAsStream("firebase.properties") ?: return
    val config = DesktopFirebaseConfig.from(resource.use { Properties().apply { load(it) } }) ?: return
    DesktopFirebase.start(config, File(desktopDataDirectory(), "firebase"))
}

private fun runWindow() = application(exitProcessOnExit = false) {
    val iconBytes = checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")).use { it.readBytes() }
    val icon = BitmapPainter(Image.makeFromEncoded(iconBytes).toComposeImageBitmap())
    Window(onCloseRequest = ::exitApplication, title = APP_TITLE, icon = icon) {
        AppRoot()
    }
}
