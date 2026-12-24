package com.trader.salesmanager.ui.scanner

import androidx.compose.runtime.Composable

/**
 * Reads one barcode with the platform's camera, over the whole screen.
 *
 * Screens take it as an optional part and show no scan button without it: a USB scanner on a computer types the
 * code into the field that has the focus.
 */
typealias BarcodeScanner = @Composable (onBarcodeDetected: (String) -> Unit, onDismiss: () -> Unit) -> Unit
