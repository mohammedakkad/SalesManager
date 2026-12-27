package com.trader.salesmanager.ui.input

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What a keyboard shortcut opens; the same places as the buttons of the main pages. */
enum class Shortcut { NEW_SALE, HOME, CUSTOMERS, STOCK, DEBTS, REPORTS, SALES, SETTINGS }

/** The keyboard and the USB barcode scanner of a computer. Phones and tablets have none ([LocalComputerInput] is null). */
class ComputerInput {
    private val _shortcuts = MutableSharedFlow<Shortcut>(extraBufferCapacity = 1)
    private val _scans = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val shortcuts: Flow<Shortcut> = _shortcuts.asSharedFlow()
    internal val scans: Flow<String> = _scans.asSharedFlow()

    /** True while the visible page has a use for a barcode. */
    val wantsScans: Boolean get() = _scans.subscriptionCount.value > 0

    fun press(shortcut: Shortcut) { _shortcuts.tryEmit(shortcut) }
    fun scanned(code: String) { _scans.tryEmit(code) }
}

val LocalComputerInput = staticCompositionLocalOf<ComputerInput?> { null }

/** Gives the page every barcode read by a USB scanner while it is shown. */
@Composable
internal fun OnUsbScan(onScan: (String) -> Unit) {
    val input = LocalComputerInput.current ?: return
    val current by rememberUpdatedState(onScan)
    LaunchedEffect(input) { input.scans.collect { current(it) } }
}

/**
 * On a computer, Enter in a field that has no other use for it presses the form's button. [input] is the page's
 * [LocalComputerInput]: a composable modifier would run again with every typed character (RecompositionGuardTest).
 */
internal fun Modifier.submitOnEnter(input: ComputerInput?, enabled: Boolean, onSubmit: () -> Unit): Modifier {
    if (input == null) return this
    return onKeyEvent { event ->
        val submits = enabled && event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)
        if (submits) onSubmit()
        submits
    }
}
