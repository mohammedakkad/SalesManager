package com.trader.salesmanager.desktop

import com.trader.core.domain.free.FreeQuota
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.data.repository.ThemeSettingsImpl
import com.trader.core.data.repository.WelcomeSettingsImpl
import com.trader.core.domain.repository.ThemeSettings
import com.trader.salesmanager.ui.activation.ActivationViewModel
import com.trader.salesmanager.ui.activation.MerchantWatcherViewModel
import com.trader.salesmanager.ui.input.ComputerInput
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.navigation.SellerNavHost
import com.trader.salesmanager.ui.theme.SalesManagerTheme
import com.trader.core.data.repository.ConfirmedAccountImpl
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.koin.core.Koin

/** The whole application in the shared right-to-left theme: the shared navigation with the desktop's screens. */
@Composable
fun SellerApp(koin: Koin, input: ComputerInput = ComputerInput(), pendingNavigation: String? = null, onNavigationHandled: () -> Unit = {}) {
    val theme = remember(koin) { ThemeSettingsImpl(koin.get()) }
    val messages = remember { Channel<Message>(Channel.UNLIMITED) }
    val screens = remember(koin) { DesktopSellerScreens(koin) { messages.trySend(it) } }
    CompositionLocalProvider(LocalComputerInput provides input) {
    AppFrame(theme, messages) {
        val activation = koin.screenModel { ActivationViewModel(get(), get(), ConfirmedAccountImpl(get(), System::currentTimeMillis), get(), get()) }
        val watcher = koin.screenModel { MerchantWatcherViewModel(get()) }
        val startup by activation.startupState.collectAsStateWithLifecycle()
        val state by activation.uiState.collectAsStateWithLifecycle()
        SellerNavHost(
            screens = screens,
            startupState = startup,
            merchantEvents = watcher.event,
            onCheckStartup = activation::checkStartup,
            onDeactivate = activation::deactivate,
            pendingNavigation = pendingNavigation,
            onNavigationHandled = onNavigationHandled,
            welcome = remember(koin) { WelcomeSettingsImpl(koin.get()) },
            freeQuota = remember(koin) { koin.get<FreeQuota>() },
            onStartFree = activation::startFree,
            freeStart = state.freeStart
        )
    }
    }
}

/** Shown by a build that was made without the server's identifiers: signing in is not possible (desktopApp/build.gradle.kts). */
@Composable
fun AppRoot(theme: ThemeSettings) = AppFrame(theme, null) {
    Column(Modifier.fillMaxWidth().padding(24.dp)) {
        Text(APP_TITLE, style = MaterialTheme.typography.headlineLarge)
        Text("هذه النسخة غير مهيأة للاتصال بالخادم", style = MaterialTheme.typography.bodyLarge)
    }
}

/** A line at the bottom of the window, with one thing to do about it at most. */
class Message(val text: String, val action: String? = null, val onAction: () -> Unit = {})

/** The theme and the messages at the bottom; the shared navigation lays the pages out over the window. */
@Composable
private fun AppFrame(theme: ThemeSettings, messages: Channel<Message>?, content: @Composable () -> Unit) {
    SalesManagerTheme(theme) {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(messages) {
            messages?.receiveAsFlow()?.collect {
                val length = if (it.action == null) SnackbarDuration.Short else SnackbarDuration.Long
                if (snackbar.showSnackbar(it.text, it.action, duration = length) == SnackbarResult.ActionPerformed) it.onAction()
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                content()
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
            }
        }
    }
}
