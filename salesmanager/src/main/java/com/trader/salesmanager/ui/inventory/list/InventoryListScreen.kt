package com.trader.salesmanager.ui.inventory.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.data.local.appDataStore
import com.trader.core.data.repository.StoreSettingsImpl
import com.trader.salesmanager.ui.scanner.BarcodeScannerScreen
import com.trader.salesmanager.util.export.ExportManager
import com.trader.salesmanager.util.export.ExportState
import com.trader.salesmanager.util.export.ExportSuccessBottomSheet
import com.trader.salesmanager.util.export.ExportViewModel
import com.trader.salesmanager.util.export.rememberSavedFileMessage
import org.koin.androidx.compose.koinViewModel

/** The shared stock list with Android's camera scanner, and the Excel file to share or download. */
@Composable
fun InventoryListScreen(
    onNavigateUp: () -> Unit,
    onProductClick: (String) -> Unit,
    onAddProduct: (barcode: String?) -> Unit,
    onInventorySession: () -> Unit,
    onStockReports: () -> Unit = {},
    showNavigateUp: Boolean = true,
    initialFilter: StockFilter? = null,
    onInitialFilterApplied: () -> Unit = {},
    viewModel: InventoryListViewModel = koinViewModel()
) {
    val context = LocalContext.current
    val saved = rememberSavedFileMessage()
    val storeName by remember(context) { StoreSettingsImpl(context.appDataStore).storeName }.collectAsState(initial = "")

    val exportVm: ExportViewModel = koinViewModel()
    val exportState by exportVm.state.collectAsStateWithLifecycle()
    var showExportSheet by remember {
        mutableStateOf(false)
    }

    // فتح Sheet الإجراءات تلقائياً بعد نجاح التصدير
    LaunchedEffect(exportState) {
        if (exportState is ExportState.Success) {
            showExportSheet = true
        }
    }

    // Sheet الإجراءات بعد النجاح
    if (showExportSheet && exportState is ExportState.Success) {
        val success = exportState as ExportState.Success
        val file = java.io.File(success.filePath)
        ExportSuccessBottomSheet(
            state = success,
            onShare = {
                ExportManager.shareFile(context, file, success.type.mimeType)
                showExportSheet = false
            },
            onWhatsApp = {
                ExportManager.shareToWhatsApp(context, file, success.type.mimeType)
                showExportSheet = false
            },
            onDownload = {
                if (saved.save(success)) {
                    showExportSheet = false
                    exportVm.reset()
                }
            },
            onDismiss = {
                showExportSheet = false; exportVm.reset()
            }
        )
    }

    // خطأ في التصدير
    if (exportState is ExportState.Error) {
        LaunchedEffect(exportState) {
            kotlinx.coroutines.delay(3000)
            exportVm.dismissError()
        }
    }

    InventoryListContent(
        onNavigateUp = onNavigateUp,
        onProductClick = onProductClick,
        onAddProduct = onAddProduct,
        onInventorySession = onInventorySession,
        onStockReports = onStockReports,
        showNavigateUp = showNavigateUp,
        initialFilter = initialFilter,
        onInitialFilterApplied = onInitialFilterApplied,
        viewModel = viewModel,
        isExporting = exportState is ExportState.Loading,
        onExport = { products ->
            exportVm.exportInventoryExcel(products = products, storeName = storeName, cacheDir = context.cacheDir)
        },
        barcodeScanner = { onBarcodeDetected, onDismiss -> BarcodeScannerScreen(onBarcodeDetected, onDismiss) },
        messages = saved.content
    )
}
