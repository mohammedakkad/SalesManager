package com.trader.salesmanager.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.local.DESKTOP_SETTINGS_FILE
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.DesktopMerchantGate
import com.trader.core.data.local.db.desktopDataDirectory
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.remote.DesktopFirebase
import com.trader.core.data.remote.DesktopFirebaseConfig
import com.trader.core.data.repository.ActivationState
import com.trader.core.data.repository.ThemeSettingsImpl
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import com.trader.salesmanager.ui.input.ComputerInput
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.io.File
import java.util.Properties
import kotlin.system.exitProcess
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Image
import org.koin.core.Koin

const val APP_TITLE = "مدير المبيعات"

/** Given to the application that replaces this one, so that it waits until this one has ended. */
private const val AFTER_RESTART = "--after-restart"

fun main(args: Array<String>) {
    val directory = desktopDataDirectory()
    val wait = if (AFTER_RESTART in args) 15_000L else 0L
    val instance = SingleInstance.acquire(directory, wait) { EventQueue.invokeLater(::bringToFront) } ?: return
    AppLog.start(directory)
    AppLog.info("Started")
    try {
        runApplication(directory)
    } catch (error: Throwable) {
        AppLog.error("Stopped by an error", error)
        throw error
    } finally {
        AppLog.info("Ended")
        AppLog.stop()
        instance.close()
    }
    exitProcess(0) // Firebase and AWT keep threads alive.
}

private fun runApplication(directory: File) {
    val gate = DesktopMerchantGate(directory, restart = ::restartApplication)
    val firebaseStarted = startFirebaseIfConfigured(directory)
    val database = openDesktopDatabase(gate.databaseFile)
    val store = createDesktopDataStore(File(directory, DESKTOP_SETTINGS_FILE))
    try {
        val graph = if (firebaseStarted) sellerGraph(database, store, gate) else null
        val memory = WindowMemory(store)
        val window = runBlocking { memory.restore() }
        runWindow(database, store, graph, memory, window)
        runBlocking {
            memory.save(window)
            if (graph != null) sendQueuedSales(graph.get(), ActivationState(store))
        }
        graph?.close()
    } finally {
        database.close()
    }
}

/** A last attempt to send what was just sold. What does not get through stays queued for the next start. */
private suspend fun sendQueuedSales(dispatcher: OutboxDispatcher, activation: ActivationState) {
    val code = activation.currentCode()
    if (code.isBlank()) return
    try {
        withTimeoutOrNull(5_000) { dispatcher.drain(code) }
    } catch (error: Exception) {
        AppLog.error("Sending before the end failed", error)
    }
}

/** A build without Firebase configuration runs on local data only (desktopApp/build.gradle.kts). */
private fun startFirebaseIfConfigured(directory: File): Boolean {
    val resource = Thread.currentThread().contextClassLoader.getResourceAsStream("firebase.properties") ?: return false
    val config = DesktopFirebaseConfig.from(resource.use { Properties().apply { load(it) } }) ?: return false
    DesktopFirebase.start(config, File(directory, "firebase"))
    return true
}

/** Starts the application again and ends this one: everything in it holds the previous merchant's database. */
private fun restartApplication() {
    val packaged = System.getProperty("jpackage.app-path")
    val command = if (packaged != null) listOf(packaged)
    else listOf(ProcessHandle.current().info().command().get(), "-cp", System.getProperty("java.class.path"), "com.trader.salesmanager.desktop.MainKt")
    ProcessBuilder(command + AFTER_RESTART).start()
    exitProcess(0)
}

private fun bringToFront() {
    Frame.getFrames().firstOrNull { it.isDisplayable && it.title == APP_TITLE }?.let {
        it.extendedState = it.extendedState and Frame.ICONIFIED.inv()
        it.toFront()
        it.requestFocus()
    }
}

@OptIn(FlowPreview::class)
private fun runWindow(database: AppDatabase, store: DataStore<Preferences>, graph: Koin?, memory: WindowMemory, state: WindowState) =
    application(exitProcessOnExit = false) {
        val icon = remember {
            val bytes = checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")).use { it.readBytes() }
            BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
        }
        // The tray icon carries the notifications; the jobs run for as long as the window is open.
        val tray = rememberTrayState()
        Tray(icon = icon, state = tray, tooltip = APP_TITLE, onAction = ::bringToFront)
        LaunchedEffect(Unit) {
            runBackgroundJobs(database, store, graph) { title, body -> tray.sendNotification(Notification(title, body)) }
        }
        LaunchedEffect(Unit) {
            snapshotFlow { listOf(state.placement, state.position, state.size) }.debounce(1_000).collect { memory.save(state) }
        }
        Window(onCloseRequest = ::exitApplication, state = state, title = APP_TITLE, icon = icon) {
            LaunchedEffect(Unit) { window.minimumSize = Dimension(MIN_WINDOW_WIDTH, MIN_WINDOW_HEIGHT) }
            val input = remember { ComputerInput() }
            DisposableEffect(input) {
                val keyboard = KeyboardInput(input)
                val manager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                manager.addKeyEventDispatcher(keyboard)
                onDispose { manager.removeKeyEventDispatcher(keyboard) }
            }
            if (graph != null) SellerApp(graph, input) else AppRoot(remember { ThemeSettingsImpl(store) })
        }
    }
