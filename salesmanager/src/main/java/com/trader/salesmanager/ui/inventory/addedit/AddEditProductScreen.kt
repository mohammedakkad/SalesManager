package com.trader.salesmanager.ui.inventory.addedit

import androidx.compose.runtime.Composable
import com.trader.salesmanager.ui.scanner.BarcodeScannerScreen
import org.koin.androidx.compose.koinViewModel

/** The shared product form with Android's camera scanner. */
@Composable
fun AddEditProductScreen(
    productId: String? = null,
    initialBarcode: String? = null,
    onNavigateUp: () -> Unit,
    viewModel: AddEditProductViewModel = koinViewModel()
) = AddEditProductContent(
    productId = productId,
    initialBarcode = initialBarcode,
    onNavigateUp = onNavigateUp,
    viewModel = viewModel,
    barcodeScanner = { onBarcodeDetected, onDismiss -> BarcodeScannerScreen(onBarcodeDetected, onDismiss) }
)
