package com.trader.salesmanager.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.trader.salesmanager.ui.theme.appColors
import kotlinx.coroutines.launch

/**
 * A short form over the page it belongs to: a sheet from below on a phone, a dialog in a wide window.
 * With [keep] a touch beside it does not close it, because something was typed; while [busy] nothing closes it.
 * [content] gets what closes it, with its movement.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    title: String, onClose: () -> Unit, keep: Boolean, busy: Boolean, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    val closed by rememberUpdatedState(onClose)
    val held by rememberUpdatedState(busy)
    if (LocalWideLayout.current) {
        val close = { if (!held) closed() }
        Dialog(close, DialogProperties(dismissOnClickOutside = !keep)) {
            Surface(modifier.widthIn(max = 460.dp).fillMaxWidth(), shape = MaterialTheme.shapes.large, color = appColors.cardBackground) {
                Form(title, close, Modifier.padding(top = 12.dp), content)
            }
        }
        return
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true) { it != SheetValue.Hidden || !held }
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { if (!held) scope.launch { sheet.hide() }.invokeOnCompletion { closed() } }
    ModalBottomSheet(
        onDismissRequest = { closed() }, modifier = modifier, sheetState = sheet, containerColor = appColors.cardBackground,
        properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = !keep)
    ) {
        Form(title, close, Modifier.imePadding(), content)
    }
}

@Composable
private fun Form(title: String, close: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(close) { Icon(Icons.Rounded.Close, "إغلاق", tint = appColors.textSecondary) }
        }
        Spacer(Modifier.height(12.dp))
        content(close)
    }
}
