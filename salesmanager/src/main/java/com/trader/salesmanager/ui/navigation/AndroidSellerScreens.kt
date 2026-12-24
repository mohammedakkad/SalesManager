package com.trader.salesmanager.ui.navigation

import com.trader.core.data.local.appDataStore
import com.trader.core.data.repository.StoreSettingsImpl
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import com.trader.salesmanager.ui.debts.DebtContact
import com.trader.salesmanager.util.openLink
import com.trader.salesmanager.util.dial
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.trader.salesmanager.ui.activation.ActivationScreen
import com.trader.salesmanager.ui.boxes.BoxesScreen
import com.trader.salesmanager.ui.chat.ChatScreen
import com.trader.salesmanager.ui.customers.addedit.CustomerFormSheet
import com.trader.salesmanager.ui.customers.details.CustomerDetailsScreen
import com.trader.salesmanager.ui.customers.list.CustomersScreen
import com.trader.salesmanager.ui.debts.DebtsScreen
import com.trader.salesmanager.ui.employees.EmployeeManagementScreen
import com.trader.salesmanager.ui.home.HomeScreen
import com.trader.salesmanager.ui.inventory.addedit.AddEditProductScreen
import com.trader.salesmanager.ui.inventory.detail.ProductDetailScreen
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsScreen
import com.trader.salesmanager.ui.inventory.invoice.invoiceDraftJson
import com.trader.salesmanager.ui.inventory.list.InventoryListScreen
import com.trader.salesmanager.ui.inventory.list.StockFilter
import com.trader.salesmanager.ui.inventory.reports.StockReportsScreen
import com.trader.salesmanager.ui.inventory.session.InventorySessionScreen
import com.trader.salesmanager.ui.payments.PaymentMethodsScreen
import com.trader.salesmanager.ui.reports.DayTransactionsScreen
import com.trader.salesmanager.ui.reports.ReportsScreen
import com.trader.salesmanager.ui.returns.ReturnProcessScreen
import com.trader.salesmanager.ui.settings.SettingsScreen
import com.trader.salesmanager.ui.settings.backup.BackupScreen
import com.trader.salesmanager.ui.settings.sessions.SessionsScreen
import com.trader.salesmanager.ui.transactions.addedit.AddEditTransactionScreen
import com.trader.salesmanager.ui.transactions.addedit.AddEditTransactionViewModel
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsScreen
import com.trader.salesmanager.ui.transactions.list.TransactionsScreen
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Connects each route of the shared graph to its Android screen. */
internal object AndroidSellerScreens : SellerScreens {
    @Composable
    override fun Activation(onActivated: () -> Unit, onFreeStart: () -> Unit) =
        ActivationScreen(onActivated = onActivated, onFreeStart = onFreeStart, viewModel = koinViewModel())

    @Composable
    override fun Home(
        onNavigateToTransactions: () -> Unit,
        onNavigateToSettings: () -> Unit,
        onNavigateToChat: () -> Unit,
        onAddTransaction: () -> Unit,
        onTransactionClick: (Long) -> Unit,
        onCustomerClick: (Long) -> Unit,
    ) =
        HomeScreen(
            onNavigateToTransactions = onNavigateToTransactions,
            onNavigateToSettings = onNavigateToSettings,
            onNavigateToChat = onNavigateToChat,
            onAddTransaction = onAddTransaction,
            onTransactionClick = onTransactionClick,
            onCustomerClick = onCustomerClick,
            viewModel = koinViewModel(),
            syncViewModel = koinViewModel()
        )

    @Composable
    override fun Customers(
        onNavigateUp: () -> Unit,
        onCustomerClick: (Long) -> Unit,
        onAddCustomer: () -> Unit,
    ) =
        CustomersScreen(
            onNavigateUp = onNavigateUp,
            onCustomerClick = onCustomerClick,
            onAddCustomer = onAddCustomer,
            showNavigateUp = false,
            viewModel = koinViewModel()
        )

    @Composable
    override fun CustomerForm(customerId: Long?, onClose: () -> Unit) =
        CustomerFormSheet(customerId, onClose, viewModel = koinViewModel())

    @Composable
    override fun CustomerDetails(
        customerId: Long,
        onNavigateUp: () -> Unit,
        onEditCustomer: () -> Unit,
        onAddTransaction: () -> Unit,
        onTransactionClick: (Long) -> Unit,
    ) =
        CustomerDetailsScreen(
            customerId = customerId,
            onNavigateUp = onNavigateUp,
            onEditCustomer = onEditCustomer,
            onAddTransaction = onAddTransaction,
            onTransactionClick = onTransactionClick
        )

    @Composable
    override fun Transactions(
        onNavigateUp: () -> Unit,
        onTransactionClick: (Long) -> Unit,
        onAddTransaction: () -> Unit,
    ) =
        TransactionsScreen(
            onNavigateUp = onNavigateUp,
            onTransactionClick = onTransactionClick,
            onAddTransaction = onAddTransaction,
            viewModel = koinViewModel()
        )

    @Composable
    override fun AddEditTransaction(
        transactionId: Long?,
        preselectedCustomerId: Long?,
        invoiceLinesJson: String?,
        onInvoiceLinesApplied: () -> Unit,
        onNavigateUp: () -> Unit,
        onNavigateToInvoiceItems: (customerName: String, existingLinesJson: String?) -> Unit,
    ) {
        val viewModel: AddEditTransactionViewModel = koinViewModel()
        LaunchedEffect(invoiceLinesJson) {
            viewModel.applyInvoiceLinesFromJson(invoiceLinesJson ?: return@LaunchedEffect)
            onInvoiceLinesApplied()
        }
        AddEditTransactionScreen(
            transactionId = transactionId,
            preselectedCustomerId = preselectedCustomerId,
            onNavigateUp = onNavigateUp,
            onNavigateToInvoiceItems = onNavigateToInvoiceItems,
            viewModel = viewModel
        )
    }

    @Composable
    override fun TransactionDetails(
        transactionId: Long,
        onNavigateUp: () -> Unit,
        onEdit: (Long) -> Unit,
        onNavigateToReturn: (Long) -> Unit,
    ) =
        TransactionDetailsScreen(
            transactionId = transactionId,
            onNavigateUp = onNavigateUp,
            onEdit = onEdit,
            onNavigateToReturn = onNavigateToReturn
        )

    @Composable
    override fun Debts(onNavigateUp: () -> Unit, onCustomerClick: (Long) -> Unit) {
        val context = LocalContext.current
        val storeName by remember(context) { StoreSettingsImpl(context.appDataStore).storeName }.collectAsState("")
        DebtsScreen(
            onNavigateUp = onNavigateUp,
            onCustomerClick = onCustomerClick,
            showNavigateUp = false,
            contact = remember(context, storeName) { DebtContact(storeName, context::dial, context::openLink) },
            viewModel = koinViewModel()
        )
    }

    @Composable
    override fun Reports(onNavigateUp: () -> Unit, onViewDayTransactions: (Long) -> Unit) =
        ReportsScreen(
            onNavigateUp = onNavigateUp,
            onViewDayTransactions = onViewDayTransactions,
            showNavigateUp = false
        )

    @Composable
    override fun PaymentMethods(onNavigateUp: () -> Unit) =
        PaymentMethodsScreen(onNavigateUp = onNavigateUp, viewModel = koinViewModel())

    @Composable
    override fun CashBoxes(onNavigateUp: () -> Unit) =
        BoxesScreen(onNavigateUp = onNavigateUp)

    @Composable
    override fun Settings(
        onNavigateUp: () -> Unit,
        onNavigateToPaymentMethods: () -> Unit,
        onNavigateToCashBoxes: () -> Unit,
        onNavigateToChat: () -> Unit,
        onNavigateToBackup: () -> Unit,
    ) =
        SettingsScreen(
            onNavigateUp = onNavigateUp,
            onNavigateToPaymentMethods = onNavigateToPaymentMethods,
            onNavigateToCashBoxes = onNavigateToCashBoxes,
            onNavigateToChat = onNavigateToChat,
            onNavigateToBackup = onNavigateToBackup
        )

    @Composable
    override fun Backup(onNavigateUp: () -> Unit) =
        BackupScreen(onNavigateUp = onNavigateUp)

    @Composable
    override fun Sessions(onNavigateUp: () -> Unit) =
        SessionsScreen(onNavigateUp = onNavigateUp, viewModel = koinViewModel())

    @Composable
    override fun Chat(onNavigateUp: () -> Unit) =
        ChatScreen(onNavigateUp = onNavigateUp)

    @Composable
    override fun DayTransactions(
        dateMillis: Long,
        onNavigateUp: () -> Unit,
        onTransactionClick: (Long) -> Unit,
    ) =
        DayTransactionsScreen(
            dateMillis = dateMillis,
            onNavigateUp = onNavigateUp,
            onTransactionClick = onTransactionClick,
            viewModel = koinViewModel(parameters = { parametersOf(dateMillis) })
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
    ) =
        InventoryListScreen(
            onNavigateUp = onNavigateUp,
            onProductClick = onProductClick,
            onAddProduct = onAddProduct,
            onInventorySession = onInventorySession,
            onStockReports = onStockReports,
            initialFilter = initialFilter,
            onInitialFilterApplied = onInitialFilterApplied,
            showNavigateUp = false
        )

    @Composable
    override fun AddEditProduct(productId: String?, initialBarcode: String?, onNavigateUp: () -> Unit) =
        AddEditProductScreen(productId = productId, initialBarcode = initialBarcode, onNavigateUp = onNavigateUp)

    @Composable
    override fun ProductDetail(productId: String, onNavigateUp: () -> Unit, onEdit: (String) -> Unit) =
        ProductDetailScreen(
            productId = productId,
            onNavigateUp = onNavigateUp,
            onEdit = onEdit,
            viewModel = koinViewModel(parameters = { parametersOf(productId) })
        )

    @Composable
    override fun InventorySession(onNavigateUp: () -> Unit) =
        InventorySessionScreen(onNavigateUp = onNavigateUp, viewModel = koinViewModel())

    @Composable
    override fun StockReports(onNavigateUp: () -> Unit) =
        StockReportsScreen(onNavigateUp = onNavigateUp, viewModel = koinViewModel())

    @Composable
    override fun InvoiceItems(
        customerName: String,
        existingLinesJson: String?,
        onNavigateUp: () -> Unit,
        onConfirm: (linesJson: String) -> Unit,
    ) =
        InvoiceItemsScreen(
            customerName = customerName,
            existingLinesJson = existingLinesJson,
            onNavigateUp = onNavigateUp,
            onConfirm = { lines, _ -> onConfirm(invoiceDraftJson(lines)) }
        )

    @Composable
    override fun ReturnProcess(transactionId: Long, onNavigateUp: () -> Unit, onReturnSuccess: () -> Unit) =
        ReturnProcessScreen(
            transactionId = transactionId,
            onNavigateUp = onNavigateUp,
            onReturnSuccess = onReturnSuccess,
            viewModel = koinViewModel { parametersOf(transactionId, Unit) }
        )

    @Composable
    override fun EmployeeManagement(onNavigateUp: () -> Unit) =
        EmployeeManagementScreen(onNavigateUp = onNavigateUp, viewModel = koinViewModel())
}
