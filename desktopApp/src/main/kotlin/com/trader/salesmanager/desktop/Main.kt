package com.trader.salesmanager.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.desktopDataDirectory
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.remote.DesktopFirebase
import com.trader.core.data.repository.ThemeSettingsImpl
import com.trader.core.data.remote.DesktopFirebaseConfig
import java.io.File
import java.util.Properties
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image

const val APP_TITLE = "مدير المبيعات"

fun main() {
    val firebaseStarted = startFirebaseIfConfigured()
    // Creates the database on first run; Room opens the file only when it is first queried.
    val database = openDesktopDatabase()
    runBlocking { database.paymentMethodDao().getAllPaymentMethods().first() }
    try {
        runWindow(database, createDesktopDataStore(), firebaseStarted)
    } finally {
        database.close()
    }
}

/** A build without Firebase configuration runs on local data only (desktopApp/build.gradle.kts). */
private fun startFirebaseIfConfigured(): Boolean {
    val resource = Thread.currentThread().contextClassLoader.getResourceAsStream("firebase.properties") ?: return false
    val config = DesktopFirebaseConfig.from(resource.use { Properties().apply { load(it) } }) ?: return false
    DesktopFirebase.start(config, File(desktopDataDirectory(), "firebase"))
    return true
}

private fun runWindow(database: AppDatabase, store: DataStore<Preferences>, firebaseStarted: Boolean) =
    application(exitProcessOnExit = false) {
    val iconBytes = checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")).use { it.readBytes() }
    val icon = BitmapPainter(Image.makeFromEncoded(iconBytes).toComposeImageBitmap())
    val theme = remember { ThemeSettingsImpl(store) }
    // The tray icon carries the notifications; the jobs run for as long as the window is open.
    val tray = rememberTrayState()
    Tray(icon = icon, state = tray, tooltip = APP_TITLE)
    LaunchedEffect(Unit) {
        runBackgroundJobs(database, store, firebaseStarted) { title, body -> tray.sendNotification(Notification(title, body)) }
    }
    Window(onCloseRequest = ::exitApplication, title = APP_TITLE, icon = icon) {
        AppRoot(theme)
    }
}
