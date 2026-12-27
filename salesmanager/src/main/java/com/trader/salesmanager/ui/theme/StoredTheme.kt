package com.trader.salesmanager.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.trader.core.data.local.appDataStore
import com.trader.core.data.repository.DARK_MODE_PREFERENCE
import com.trader.core.data.repository.ThemeSettingsImpl

val DARK_MODE_KEY = DARK_MODE_PREFERENCE

/** The shared theme with the appearance stored in the app's settings. */
@Composable
fun SalesManagerTheme(context: Context = LocalContext.current, content: @Composable () -> Unit) =
    SalesManagerTheme(remember(context) { ThemeSettingsImpl(context.appDataStore) }, content)
