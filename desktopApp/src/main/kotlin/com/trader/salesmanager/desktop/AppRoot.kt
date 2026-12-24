package com.trader.salesmanager.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import com.trader.core.domain.repository.ThemeSettings
import com.trader.salesmanager.ui.activation.ActivationViewModel
import com.trader.salesmanager.ui.activation.MerchantWatcherViewModel
import com.trader.salesmanager.ui.input.ComputerInput
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.navigation.SellerNavHost
import com.trader.salesmanager.ui.theme.SalesManagerTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.koin.core.Koin

/** The whole application in the shared right-to-left theme: the shared navigation with the desktop's screens. */
@Composable
fun SellerApp(koin: Koin, input: ComputerInput = ComputerInput(), pendingNavigation: String? = null, onNavigationHandled: () -> Unit = {}) {
    val theme = remember(koin) { ThemeSettingsImpl(koin.get()) }
    val messages = remember { Channel<String>(Channel.UNLIMITED) }
    val screens = remember(koin) { DesktopSellerScreens(koin) { messages.trySend(it) } }
    CompositionLocalProvider(LocalComputerInput provides input) {
    AppFrame(theme, messages) {
        val activation = koin.screenModel { ActivationViewModel(get(), get()) }
        val watcher = koin.screenModel { MerchantWatcherViewModel(get()) }
        val startup by activation.startupState.collectAsStateWithLifecycle()
        SellerNavHost(
            screens = screens,
            startupState = startup,
            merchantEvents = watcher.event,
            onCheckStartup = activation::checkStartup,
            onDeactivate = activation::deactivate,
            pendingNavigation = pendingNavigation,
            onNavigationHandled = onNavigationHandled
        )
    }
    }
}

/** Shown by a build that was made without the server's identifiers: signing in is not possible (desktopApp/build.gradle.kts). */
@Composable
fun AppRoot(theme: ThemeSettings) = AppFrame(theme, null) {
    Column(Modifier.padding(24.dp)) {
        Text(APP_TITLE, style = MaterialTheme.typography.displayMedium)
        Text("هذه النسخة غير مهيأة للاتصال بالخادم", style = MaterialTheme.typography.bodyLarge)
    }
}

/** The theme, the messages at the bottom, and a centred column as wide as WideScreenContainer allows on Android. */
@Composable
private fun AppFrame(theme: ThemeSettings, messages: Channel<String>?, content: @Composable () -> Unit) {
    SalesManagerTheme(theme) {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(messages) { messages?.receiveAsFlow()?.collect { snackbar.showSnackbar(it) } }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 840.dp).fillMaxWidth().fillMaxHeight()) { content() }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
            }
        }
    }
}
