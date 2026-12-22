package com.trader.salesmanager.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.trader.core.domain.repository.ThemeSettings
import com.trader.salesmanager.ui.theme.SalesManagerTheme

/** Empty shell of the desktop app (K1.4) in the shared right-to-left theme. Screens arrive with K7. */
@Composable
fun AppRoot(theme: ThemeSettings) {
    SalesManagerTheme(theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(24.dp)) {
                Text(APP_TITLE, style = MaterialTheme.typography.displayMedium)
            }
        }
    }
}
