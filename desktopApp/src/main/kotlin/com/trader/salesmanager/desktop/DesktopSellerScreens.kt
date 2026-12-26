package com.trader.salesmanager.desktop

import com.trader.salesmanager.ui.debts.DebtContact
import com.trader.salesmanager.ui.theme.appColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trader.core.data.repository.ConfirmedAccountImpl
import com.trader.core.data.repository.StoreSettingsImpl
import com.trader.core.domain.repository.ActivationRepository
import com.trader.salesmanager.ui.activation.ActivationScreen
import com.trader.salesmanager.ui.activation.ActivationViewModel
import com.trader.salesmanager.ui.boxes.BoxesContent
import com.trader.salesmanager.ui.boxes.BoxesViewModel
import com.trader.salesmanager.ui.chat.ChatContent
import com.trader.salesmanager.ui.chat.ChatViewModel
import com.trader.salesmanager.ui.customers.addedit.CustomerFormSheet
import com.trader.salesmanager.ui.customers.addedit.AddEditCustomerViewModel
import com.trader.salesmanager.ui.customers.details.CustomerDetailsContent
import com.trader.salesmanager.ui.customers.details.CustomerDetailsViewModel
import com.trader.salesmanager.ui.customers.list.CustomersScreen
import com.trader.salesmanager.ui.customers.list.CustomersViewModel
import com.trader.salesmanager.ui.debts.DebtsScreen
import com.trader.salesmanager.ui.debts.DebtsViewModel
import com.trader.salesmanager.ui.employees.EmployeeManagementScreen
import com.trader.salesmanager.ui.employees.EmployeeManagementViewModel
import com.trader.salesmanager.ui.home.HomeScreen
import com.trader.salesmanager.ui.home.HomeViewModel
import com.trader.salesmanager.ui.home.SyncStatusViewModel
import com.trader.salesmanager.ui.inventory.addedit.AddEditProductContent
import com.trader.salesmanager.ui.inventory.addedit.AddEditProductViewModel
import com.trader.salesmanager.ui.inventory.detail.ProductDetailScreen
import com.trader.salesmanager.ui.inventory.detail.ProductDetailViewModel
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsContent
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsViewModel
import com.trader.salesmanager.ui.inventory.invoice.invoiceDraftJson
import com.trader.salesmanager.ui.inventory.list.InventoryListContent
import com.trader.salesmanager.ui.inventory.list.InventoryListViewModel
import com.trader.salesmanager.ui.inventory.list.StockFilter
import com.trader.salesmanager.ui.inventory.reports.StockReportsScreen
import com.trader.salesmanager.ui.inventory.reports.StockReportsViewModel
import com.trader.salesmanager.ui.inventory.session.InventorySessionScreen
import com.trader.salesmanager.ui.inventory.session.InventorySessionViewModel
import com.trader.salesmanager.ui.navigation.SellerScreens
import com.trader.salesmanager.ui.payments.PaymentMethodsScreen
import com.trader.salesmanager.ui.payments.PaymentMethodsViewModel
import com.trader.salesmanager.ui.reports.DayTransactionsScreen
import com.trader.salesmanager.ui.reports.DayTransactionsViewModel
import com.trader.salesmanager.ui.reports.ReportExportAction
import com.trader.salesmanager.ui.reports.ReportsContent
import com.trader.salesmanager.ui.reports.ReportsViewModel
import com.trader.salesmanager.ui.returns.ReturnProcessScreen
import com.trader.salesmanager.ui.returns.ReturnViewModel
import com.trader.salesmanager.ui.settings.SettingItem
import com.trader.salesmanager.ui.settings.SettingsContent
import com.trader.salesmanager.ui.settings.backup.BACKUP_FILE_EXTENSION
import com.trader.salesmanager.ui.settings.backup.BackupContent
import com.trader.salesmanager.ui.settings.backup.BackupLedger
import com.trader.salesmanager.ui.settings.backup.ExportPasswordDialog
import com.trader.salesmanager.ui.settings.backup.ImportConfirmDialog
import com.trader.salesmanager.ui.settings.backup.ImportPasswordDialog
import com.trader.salesmanager.ui.settings.sessions.SessionsScreen
import com.trader.salesmanager.ui.settings.sessions.SessionsViewModel
import com.trader.salesmanager.ui.transactions.addedit.AddEditTransactionContent
import com.trader.salesmanager.ui.transactions.addedit.AddEditTransactionViewModel
import com.trader.salesmanager.ui.transactions.details.InvoiceExportAction
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsContent
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsViewModel
import com.trader.salesmanager.ui.transactions.list.TransactionsScreen
import com.trader.salesmanager.ui.transactions.list.TransactionsViewModel
import com.trader.salesmanager.util.invoiceText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.Koin

/** The view model of the current screen (back stack entry), built from the application's [Koin]. */
@Composable
internal inline fun <reified T : ViewModel> Koin.screenModel(noinline create: Koin.(CreationExtras) -> T): T =
    viewModel { create(this) }

/** Connects each route of the shared graph to its screen, with the desktop's files, printer and dialogs. */
internal class DesktopSellerScreens(private val koin: Koin, private val show: (Message) -> Unit) : SellerScreens {
    private val say: (String) -> Unit = { show(Message(it)) }
    private val storeSettings = StoreSettingsImpl(koin.get())
    private val computer = koin.getOrNull<Computer>() ?: Computer()

    @Composable
    private fun actions(): DesktopActions {
        val scope = rememberCoroutineScope()
        return remember(scope) {
            val pdf = PdfSaver({ computer.whereToSave("حفظ PDF", it) }, computer.showFolder)
            DesktopActions(scope, show, pdf, computer.saver("حفظ Excel", ".xlsx"), computer.print, computer.browse, computer.openFile)
        }
    }

    @Composable
    private fun storeName(): String = storeSettings.storeName.collectAsState("").value

    @Composable
    override fun Activation(onActivated: () -> Unit, onFreeUse: () -> Unit) =
        ActivationScreen(onActivated, onFreeUse, koin.screenModel { ActivationViewModel(get(), get(), ConfirmedAccountImpl(get(), System::currentTimeMillis), get(), get()) })

    @Composable
    override fun Home(
        onNavigateToTransactions: () -> Unit,
        onNavigateToSettings: () -> Unit,
        onNavigateToChat: () -> Unit,
        onAddTransaction: () -> Unit,
        onTransactionClick: (Long) -> Unit,
        onCustomerClick: (Long) -> Unit,
    ) = HomeScreen(
        onNavigateToTransactions = onNavigateToTransactions,
        onNavigateToSettings = onNavigateToSettings,
        onNavigateToChat = onNavigateToChat,
        onAddTransaction = onAddTransaction,
        onTransactionClick = onTransactionClick,
        onCustomerClick = onCustomerClick,
        viewModel = koin.screenModel { HomeViewModel(get(), get(), get(), get()) },
        syncViewModel = koin.screenModel { SyncStatusViewModel(get(), get()) }
    )

    @Composable
    override fun Customers(onNavigateUp: () -> Unit, onCustomerClick: (Long) -> Unit, onAddCustomer: () -> Unit) =
        CustomersScreen(onNavigateUp, onCustomerClick, onAddCustomer, showNavigateUp = false, viewModel = koin.screenModel { CustomersViewModel(get()) })

    @Composable
    override fun CustomerForm(customerId: Long?, onClose: () -> Unit) =
        CustomerFormSheet(customerId, onClose, viewModel = koin.screenModel { AddEditCustomerViewModel(get()) })

    @Composable
    override fun CustomerDetails(
        customerId: Long,
        onNavigateUp: () -> Unit,
        onEditCustomer: () -> Unit,
        onAddTransaction: () -> Unit,
        onTransactionClick: (Long) -> Unit,
    ) {
        val actions = actions()
        val storeName = storeName()
        CustomerDetailsContent(
            customerId = customerId,
            onNavigateUp = onNavigateUp,
            onEditCustomer = onEditCustomer,
            onAddTransaction = onAddTransaction,
            onTransactionClick = onTransactionClick,
            viewModel = koin.screenModel { CustomerDetailsViewModel(get(), get(), customerId) },
            isExporting = actions.isExporting,
            onExportStatement = { customer, transactions -> actions.saveStatement(customer, transactions, storeName) },
            onCall = actions::call,
            onOpenWhatsApp = actions::open
        )
    }

    @Composable
    override fun Transactions(onNavigateUp: () -> Unit, onTransactionClick: (Long) -> Unit, onAddTransaction: () -> Unit) =
        TransactionsScreen(onNavigateUp, onTransactionClick, onAddTransaction, koin.screenModel { TransactionsViewModel(get(), get(), get()) })

    @Composable
    override fun AddEditTransaction(
        transactionId: Long?,
        preselectedCustomerId: Long?,
        invoiceLinesJson: String?,
        onInvoiceLinesApplied: () -> Unit,
        onNavigateUp: () -> Unit,
        onNavigateToInvoiceItems: (customerName: String, existingLinesJson: String?) -> Unit,
    ) {
        val viewModel = koin.screenModel { extras ->
            AddEditTransactionViewModel(get(), get(), get(), get(), get(), get<ActivationRepository>(), get(), extras.createSavedStateHandle())
        }
        LaunchedEffect(invoiceLinesJson) {
            viewModel.applyInvoiceLinesFromJson(invoiceLinesJson ?: return@LaunchedEffect)
            onInvoiceLinesApplied()
        }
        AddEditTransactionContent(
            transactionId = transactionId,
            preselectedCustomerId = preselectedCustomerId,
            onNavigateUp = onNavigateUp,
            onNavigateToInvoiceItems = onNavigateToInvoiceItems,
            viewModel = viewModel,
            paymentMethods = koin.get()
        )
    }

    @Composable
    override fun TransactionDetails(
        transactionId: Long,
        onNavigateUp: () -> Unit,
        onEdit: (Long) -> Unit,
        onNavigateToReturn: (Long) -> Unit,
    ) {
        val actions = actions()
        val storeName = storeName()
        TransactionDetailsContent(
            transactionId = transactionId,
            onNavigateUp = onNavigateUp,
            onEdit = onEdit,
            onNavigateToReturn = onNavigateToReturn,
            viewModel = koin.screenModel { TransactionDetailsViewModel(transactionId, get(), get(), get(), get(), get(), get(), get()) },
            isExporting = actions.isExporting,
            exportAction = null,
            onExportPdf = { action, sale ->
                if (action == InvoiceExportAction.PRINT) actions.printInvoice(sale, storeName) else actions.saveInvoice(sale, storeName)
            },
            onShareText = { sale -> sale.transaction?.let { actions.shareText(invoiceText(it, sale.invoiceItems, storeName)) } }
        )
    }

    @Composable
    override fun Debts(onNavigateUp: () -> Unit, onCustomerClick: (Long) -> Unit) {
        val actions = actions()
        val storeName = storeName()
        val contact = remember(actions, storeName) { DebtContact(storeName, actions::call, actions::open) }
        DebtsScreen(onNavigateUp, onCustomerClick, showNavigateUp = false, contact, koin.screenModel { DebtsViewModel(get(), get()) })
    }

    @Composable
    override fun Reports(onNavigateUp: () -> Unit, onViewDayTransactions: (Long) -> Unit) {
        val actions = actions()
        val storeName = storeName()
        val viewModel = koin.screenModel { ReportsViewModel(get(), get(), get(), Dispatchers.Default) }
        ReportsContent(
            onNavigateUp = onNavigateUp,
            onViewDayTransactions = onViewDayTransactions,
            showNavigateUp = false,
            viewModel = viewModel,
            isExporting = actions.isExporting,
            exportAction = null,
            onExportExcel = { actions.saveSales(it, storeName) },
            onExportPdf = { action ->
                val report = viewModel.buildMonthlyReportData(storeName)
                if (action == ReportExportAction.PRINT) actions.printReport(report) else actions.saveReport(report)
            }
        )
    }

    @Composable
    override fun PaymentMethods(onNavigateUp: () -> Unit) =
        PaymentMethodsScreen(onNavigateUp = onNavigateUp, viewModel = koin.screenModel { PaymentMethodsViewModel(get()) })

    @Composable
    override fun CashBoxes(onNavigateUp: () -> Unit) =
        BoxesContent(onNavigateUp = onNavigateUp, viewModel = koin.screenModel { BoxesViewModel(get(), get()) }, onError = say)

    @Composable
    override fun Settings(
        onNavigateUp: () -> Unit,
        onNavigateToPaymentMethods: () -> Unit,
        onNavigateToCashBoxes: () -> Unit,
        onNavigateToChat: () -> Unit,
        onNavigateToBackup: () -> Unit,
    ) = SettingsContent(
        storeSettings = storeSettings,
        lowStockSettingsRepository = koin.get(),
        onNavigateUp = onNavigateUp,
        onNavigateToPaymentMethods = onNavigateToPaymentMethods,
        onNavigateToCashBoxes = onNavigateToCashBoxes,
        onNavigateToChat = onNavigateToChat,
        onNavigateToBackup = onNavigateToBackup,
        onMerchantCodeCopied = { say("تم نسخ الكود") },
        scheduleLowStockCheck = { }, // DesktopLowStockJob follows the stored setting
        appUpdateItem = { UpdateItem() }
    )

    @Composable
    private fun UpdateItem() {
        val updates = remember { koin.get<DesktopUpdates>() }
        val actions = actions()
        val scope = rememberCoroutineScope()
        val release = updates.available
        SettingItem(
            icon = Icons.Rounded.SystemUpdate,
            title = "تحديث التطبيق",
            subtitle = when {
                updates.isChecking -> "جاري التحقق..."
                release != null -> "يوجد تحديث — الإصدار ${release.version} — اضغط لفتح صفحة التنزيل"
                else -> "الإصدار ${updates.current} — اضغط للتحقق من التحديثات"
            },
            color = if (release != null) appColors.warning else appColors.textSecondary,
            onClick = {
                if (release != null) actions.open(release.page)
                else scope.launch {
                    if (!updates.check()) say("تعذّر التحقق من التحديثات. تأكد من الاتصال بالإنترنت.")
                    else if (updates.available == null) say("لديك أحدث إصدار")
                }
            }
        )
    }

    @Composable
    override fun Backup(onNavigateUp: () -> Unit) {
        val viewModel = koin.screenModel {
            val activation = get<ActivationRepository>()
            DesktopBackupViewModel(BackupLedger(get(), "", currentMerchant = { activation.getMerchantCode() }), get(),
                computer.saver("حفظ النسخة الاحتياطية", ".$BACKUP_FILE_EXTENSION"), { computer.whatToOpen("اختيار نسخة احتياطية") })
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val lastBackupAt by storeSettings.lastBackupAt.collectAsState(null)
        LaunchedEffect(state.message) { state.message?.let { say(it); viewModel.messageShown() } }
        BackupContent(onNavigateUp, lastBackupAt, state.isExporting, state.isImporting, viewModel::requestExport, viewModel::chooseImport)
        if (state.asksNewPassword) ExportPasswordDialog(viewModel::export, viewModel::dismiss)
        if (state.locked != null) ImportPasswordDialog(viewModel::unlock, viewModel::dismiss)
        if (state.pending != null) ImportConfirmDialog(viewModel::restore, viewModel::dismiss)
    }

    @Composable
    override fun Sessions(onNavigateUp: () -> Unit) =
        SessionsScreen(onNavigateUp, koin.screenModel { SessionsViewModel(get(), get()) })

    @Composable
    override fun Chat(onNavigateUp: () -> Unit) =
        ChatContent(onNavigateUp, koin.screenModel { ChatViewModel(get(), get(), get()) }, backHandler = { _, _ -> })

    @Composable
    override fun DayTransactions(dateMillis: Long, onNavigateUp: () -> Unit, onTransactionClick: (Long) -> Unit) =
        DayTransactionsScreen(
            dateMillis = dateMillis,
            onNavigateUp = onNavigateUp,
            onTransactionClick = onTransactionClick,
            viewModel = koin.screenModel { DayTransactionsViewModel(get(), dateMillis) }
        )

    @Composable
    override fun Inventory(
        onNavigateUp: () -> Unit,
        onProductClick: (String) -> Unit,
        onAddProduct: (barcode: String?) -> Unit,
        onInventorySession: () -> Unit,
        onStockReports: () -> Unit,
        initialFilter: StockFilter?,
        onInitialFilterApplied: () -> Unit,
    ) {
        val actions = actions()
        val storeName = storeName()
        InventoryListContent(
            onNavigateUp = onNavigateUp,
            onProductClick = onProductClick,
            onAddProduct = onAddProduct,
            onInventorySession = onInventorySession,
            onStockReports = onStockReports,
            showNavigateUp = false,
            initialFilter = initialFilter,
            onInitialFilterApplied = onInitialFilterApplied,
            viewModel = koin.screenModel { InventoryListViewModel(get(), get()) },
            isExporting = actions.isExporting,
            onExport = { actions.saveStock(it, storeName) },
            barcodeScanner = null
        )
    }

    @Composable
    override fun AddEditProduct(productId: String?, initialBarcode: String?, onNavigateUp: () -> Unit) =
        AddEditProductContent(productId, initialBarcode, onNavigateUp, koin.screenModel { AddEditProductViewModel(get()) }, barcodeScanner = null)

    @Composable
    override fun ProductDetail(productId: String, onNavigateUp: () -> Unit, onEdit: (String) -> Unit) =
        ProductDetailScreen(
            productId = productId,
            onNavigateUp = onNavigateUp,
            onEdit = onEdit,
            viewModel = koin.screenModel { ProductDetailViewModel(get(), get(), productId) }
        )

    @Composable
    override fun InventorySession(onNavigateUp: () -> Unit) =
        InventorySessionScreen(onNavigateUp = onNavigateUp, viewModel = koin.screenModel { InventorySessionViewModel(get(), get(), get()) })

    @Composable
    override fun StockReports(onNavigateUp: () -> Unit) =
        StockReportsScreen(onNavigateUp, koin.screenModel { StockReportsViewModel(get(), get(), Dispatchers.Default) })

    @Composable
    override fun InvoiceItems(
        customerName: String,
        existingLinesJson: String?,
        onNavigateUp: () -> Unit,
        onConfirm: (linesJson: String) -> Unit,
    ) = InvoiceItemsContent(
        customerName = customerName,
        onNavigateUp = onNavigateUp,
        existingLinesJson = existingLinesJson,
        onConfirm = { lines, _ -> onConfirm(invoiceDraftJson(lines)) },
        viewModel = koin.screenModel { InvoiceItemsViewModel(get()) },
        barcodeScanner = null
    )

    @Composable
    override fun ReturnProcess(transactionId: Long, onNavigateUp: () -> Unit, onReturnSuccess: () -> Unit) =
        ReturnProcessScreen(
            transactionId, onNavigateUp, onReturnSuccess,
            koin.screenModel { ReturnViewModel(get(), get(), get(), get(), transactionId) }
        )

    @Composable
    override fun EmployeeManagement(onNavigateUp: () -> Unit) =
        EmployeeManagementScreen(onNavigateUp = onNavigateUp, viewModel = koin.screenModel { EmployeeManagementViewModel(get()) })
}
