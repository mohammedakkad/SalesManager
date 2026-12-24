package com.trader.salesmanager.ui.customers.details

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.data.local.appDataStore
import com.trader.core.data.repository.StoreSettingsImpl
import com.trader.salesmanager.util.export.ExportManager
import com.trader.salesmanager.util.export.ExportState
import com.trader.salesmanager.util.export.ExportSuccessBottomSheet
import com.trader.salesmanager.util.export.ExportViewModel
import com.trader.salesmanager.util.export.saveExportToDownloads
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** The shared customer page with Android's dialer, WhatsApp, and the statement as a file to share or download. */
@Composable
fun CustomerDetailsScreen(
    customerId: Long,
    onNavigateUp: () -> Unit,
    onEditCustomer: () -> Unit,
    onAddTransaction: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    viewModel: CustomerDetailsViewModel = koinViewModel(parameters = { parametersOf(customerId) })
) {
    val context = LocalContext.current
    val storeName by remember(context) { StoreSettingsImpl(context.appDataStore).storeName }.collectAsState(initial = "")

    val exportVm: ExportViewModel = koinViewModel()
    val exportState by exportVm.state.collectAsStateWithLifecycle()
    var showExportSheet by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(exportState) {
        if (exportState is ExportState.Success) showExportSheet = true
    }

    if (showExportSheet && exportState is ExportState.Success) {
        val success = exportState as ExportState.Success
        val file = java.io.File(success.filePath)
        ExportSuccessBottomSheet(
            state = success,
            onShare = {
                ExportManager.shareFile(context, file, success.type.mimeType); showExportSheet = false
            },
            onWhatsApp = {
                ExportManager.shareToWhatsApp(context, file, success.type.mimeType); showExportSheet = false
            },
            onDownload = {
                if (saveExportToDownloads(context, file, success.fileName)) {
                    showExportSheet = false; exportVm.reset()
                }
            },
            onDismiss = {
                showExportSheet = false; exportVm.reset()
            }
        )
    }

    CustomerDetailsContent(
        customerId = customerId,
        onNavigateUp = onNavigateUp,
        onEditCustomer = onEditCustomer,
        onAddTransaction = onAddTransaction,
        onTransactionClick = onTransactionClick,
        viewModel = viewModel,
        isExporting = exportState is ExportState.Loading,
        onExportStatement = { customer, transactions ->
            exportVm.exportCustomerStatementPdf(
                customer = customer,
                transactions = transactions,
                storeName = storeName,
                cacheDir = context.cacheDir
            )
        },
        onCall = { phone -> context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$phone".toUri())) },
        onOpenWhatsApp = { url -> context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
    )
}
