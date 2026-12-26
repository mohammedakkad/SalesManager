package com.trader.salesmanager.ui.navigation

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.trader.core.data.repository.WelcomeSettingsImpl
import com.trader.core.data.local.appDataStore
import com.trader.salesmanager.systemPlaysLaunchMark
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.salesmanager.ui.activation.ActivationViewModel
import com.trader.salesmanager.ui.activation.MerchantWatcherViewModel
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/** The shared navigation with the Android screens. */
@Composable
fun AppNavigation(
    pendingNavigation: String? = null,
    onNavigationHandled: () -> Unit = {}
) {
    val activationVm: ActivationViewModel = koinViewModel()
    val watcherVm: MerchantWatcherViewModel = koinViewModel()
    val context = LocalContext.current
    val startupState by activationVm.startupState.collectAsStateWithLifecycle()
    val activation by activationVm.uiState.collectAsStateWithLifecycle()

    SellerNavHost(
        screens = AndroidSellerScreens,
        startupState = startupState,
        merchantEvents = watcherVm.event,
        onCheckStartup = { activationVm.checkStartup() },
        onDeactivate = { activationVm.deactivate() },
        pendingNavigation = pendingNavigation,
        onNavigationHandled = onNavigationHandled,
        welcome = remember(context) { WelcomeSettingsImpl(context.appDataStore) },
        introPlayedBySystem = systemPlaysLaunchMark,
        freeQuota = koinInject(),
        onStartFree = activationVm::startFree,
        freeStart = activation.freeStart
    )
}
