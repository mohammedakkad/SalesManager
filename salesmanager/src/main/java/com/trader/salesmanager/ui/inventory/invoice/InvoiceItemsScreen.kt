package com.trader.salesmanager.ui.inventory.invoice

import androidx.compose.runtime.Composable
import com.trader.salesmanager.ui.scanner.BarcodeScannerScreen
import org.koin.androidx.compose.koinViewModel

/** The shared invoice items with Android's camera scanner. */
@Composable
fun InvoiceItemsScreen(
    customerName: String,
    onNavigateUp: () -> Unit,
    existingLinesJson: String? = null,
    onConfirm: (lines: List<InvoiceLineItem>, totalAmount: Double) -> Unit,
    viewModel: InvoiceItemsViewModel = koinViewModel()
) = InvoiceItemsContent(
    customerName = customerName,
    onNavigateUp = onNavigateUp,
    existingLinesJson = existingLinesJson,
    onConfirm = onConfirm,
    viewModel = viewModel,
    barcodeScanner = { onBarcodeDetected, onDismiss -> BarcodeScannerScreen(onBarcodeDetected, onDismiss) }
)
