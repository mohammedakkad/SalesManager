package com.trader.salesmanager.ui.transactions.details

import android.widget.Toast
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
import com.trader.salesmanager.util.InvoiceSharer
import com.trader.salesmanager.util.export.ExportManager
import com.trader.salesmanager.util.export.ExportState
import com.trader.salesmanager.util.export.ExportSuccessBottomSheet
import com.trader.salesmanager.util.export.ExportType
import com.trader.salesmanager.util.export.ExportViewModel
import com.trader.salesmanager.util.export.rememberSavedFileMessage
import com.trader.salesmanager.util.pdf.PdfPrintManager
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** The shared sale page with Android's PDF file, print service and WhatsApp. */
@Composable
fun TransactionDetailsScreen(
    transactionId: Long,
    onNavigateUp: () -> Unit,
    onEdit: (Long) -> Unit,
    onNavigateToReturn: (Long) -> Unit,
    viewModel: TransactionDetailsViewModel = koinViewModel { parametersOf(transactionId) }
) {
    val context = LocalContext.current
    val saved = rememberSavedFileMessage()
    val storeName by remember(context) { StoreSettingsImpl(context.appDataStore).storeName }.collectAsState(initial = "")

    val exportVm: ExportViewModel = koinViewModel()
    val exportState by exportVm.state.collectAsStateWithLifecycle()
    var showExportSheet by remember {
        mutableStateOf(false)
    }
    var pendingExportAction by remember {
        mutableStateOf<InvoiceExportAction?>(null)
    }

    LaunchedEffect(exportState) {
        when (val state = exportState) {
            is ExportState.Success -> {
                if (pendingExportAction == InvoiceExportAction.PRINT &&
                    state.type == ExportType.PDF
                ) {
                    PdfPrintManager.print(context, java.io.File(state.filePath), state.fileName)
                    pendingExportAction = null
                    exportVm.reset()
                } else {
                    showExportSheet = true
                }
            }
            is ExportState.Error -> {
                Toast.makeText(context, state.message, Toast.LENGTH_LONG).show()
                pendingExportAction = null
                exportVm.dismissError()
            }
            else -> Unit
        }
    }

    if (showExportSheet && exportState is ExportState.Success) {
        val success = exportState as ExportState.Success
        val file = java.io.File(success.filePath)
        ExportSuccessBottomSheet(
            state = success,
            onShare = {
                ExportManager.shareFile(context, file, success.type.mimeType)
                showExportSheet = false
                pendingExportAction = null
                exportVm.reset()
            },
            onWhatsApp = {
                ExportManager.shareToWhatsApp(context, file, success.type.mimeType)
                showExportSheet = false
                pendingExportAction = null
                exportVm.reset()
            },
            onDownload = {
                if (saved.save(success)) {
                    showExportSheet = false
                    pendingExportAction = null
                    exportVm.reset()
                }
            },
            onPrint = {
                PdfPrintManager.print(context, file, success.fileName)
                showExportSheet = false
                pendingExportAction = null
                exportVm.reset()
            },
            onDismiss = {
                showExportSheet = false
                pendingExportAction = null
                exportVm.reset()
            }
        )
    }

    TransactionDetailsContent(
        transactionId = transactionId,
        onNavigateUp = onNavigateUp,
        onEdit = onEdit,
        onNavigateToReturn = onNavigateToReturn,
        viewModel = viewModel,
        isExporting = exportState is ExportState.Loading,
        exportAction = pendingExportAction,
        onExportPdf = { action, sale ->
            sale.transaction?.let { transaction ->
                pendingExportAction = action
                exportVm.exportInvoicePdf(
                    transaction = transaction,
                    items = sale.invoiceItems,
                    storeName = storeName,
                    customer = sale.customer,
                    priorDebtBalance = sale.priorDebtBalance,
                    currentDebtBalance = sale.currentDebtBalance,
                    returnSummary = sale.returnSummary,
                    cacheDir = context.cacheDir
                )
            }
        },
        onShareText = { sale ->
            sale.transaction?.let { transaction ->
                InvoiceSharer.shareInvoice(context, transaction, sale.invoiceItems, storeName)
            }
        },
        messages = saved.content
    )
}
