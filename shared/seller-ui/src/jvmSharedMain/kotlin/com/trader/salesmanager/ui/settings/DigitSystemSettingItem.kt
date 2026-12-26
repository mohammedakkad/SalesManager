package com.trader.salesmanager.ui.settings

import com.trader.salesmanager.ui.components.SettingRow
import com.trader.salesmanager.ui.components.SegmentedChoice
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.settings_digits_arabic_indic
import com.trader.salesmanager.sharedui.resources.settings_digits_subtitle
import com.trader.salesmanager.sharedui.resources.settings_digits_title
import com.trader.salesmanager.sharedui.resources.settings_digits_western
import androidx.compose.ui.unit.dp
import com.trader.core.util.format.AppNumberFormat
import kotlinx.coroutines.launch

/** "نظام الأرقام": Arabic-Indic (default) or Western digits for every screen, invoice and report. */
@Composable
fun DigitSystemSettingItem(onChange: suspend (AppNumberFormat.DigitSystem) -> Unit) {
    val scope = rememberCoroutineScope()
    val current = AppNumberFormat.digits
    val options = listOf(
        AppNumberFormat.DigitSystem.ARABIC_INDIC to stringResource(Res.string.settings_digits_arabic_indic),
        AppNumberFormat.DigitSystem.LATIN to stringResource(Res.string.settings_digits_western)
    )
    SettingRow(
        Icons.Rounded.Pin, stringResource(Res.string.settings_digits_title), stringResource(Res.string.settings_digits_subtitle),
        below = { SegmentedChoice(options, current, { scope.launch { onChange(it) } }, Modifier.padding(start = 36.dp, top = 8.dp)) }
    )
}
