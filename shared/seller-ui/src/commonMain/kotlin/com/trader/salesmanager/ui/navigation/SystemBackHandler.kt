package com.trader.salesmanager.ui.navigation

import androidx.compose.runtime.Composable

/** Handles the system's back action while [enabled]. A desktop window has none. */
@Composable
internal expect fun SystemBackHandler(enabled: Boolean, onBack: () -> Unit)
