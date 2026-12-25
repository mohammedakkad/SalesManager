package com.trader.salesmanager.ui.navigation

import androidx.compose.runtime.Composable
import com.trader.salesmanager.ui.inventory.list.StockFilter

/**
 * The screens shown by [SellerNavHost]; each platform supplies them. The graph owns routes, arguments and the back stack,
 * a screen owns its view model. Each function is called inside its own back stack entry.
 */
interface SellerScreens {
    /** [onFreeUse] opens the page about free use, or returns to it while it runs. */
    @Composable fun Activation(onActivated: () -> Unit, onFreeUse: () -> Unit)

    @Composable fun Home(
        onNavigateToTransactions: () -> Unit,
        onNavigateToSettings: () -> Unit,
        onNavigateToChat: () -> Unit,
        onAddTransaction: () -> Unit,
        onTransactionClick: (Long) -> Unit,
        onCustomerClick: (Long) -> Unit,
    )

    @Composable fun Customers(onNavigateUp: () -> Unit, onCustomerClick: (Long) -> Unit, onAddCustomer: () -> Unit)

    /** Shown over the open page, which stays where it is. A new customer has no [customerId]. */
    @Composable fun CustomerForm(customerId: Long?, onClose: () -> Unit)

    @Composable fun CustomerDetails(
        customerId: Long,
        onNavigateUp: () -> Unit,
        onEditCustomer: () -> Unit,
        onAddTransaction: () -> Unit,
        onTransactionClick: (Long) -> Unit,
    )

    @Composable fun Transactions(onNavigateUp: () -> Unit, onTransactionClick: (Long) -> Unit, onAddTransaction: () -> Unit)

    /** [invoiceLinesJson] is the draft returned by [InvoiceItems]; [onInvoiceLinesApplied] is called once it was taken over. */
    @Composable fun AddEditTransaction(
        transactionId: Long?,
        preselectedCustomerId: Long?,
        invoiceLinesJson: String?,
        onInvoiceLinesApplied: () -> Unit,
        onNavigateUp: () -> Unit,
        onNavigateToInvoiceItems: (customerName: String, existingLinesJson: String?) -> Unit,
    )

    @Composable fun TransactionDetails(
        transactionId: Long,
        onNavigateUp: () -> Unit,
        onEdit: (Long) -> Unit,
        onNavigateToReturn: (Long) -> Unit,
    )

    @Composable fun Debts(onNavigateUp: () -> Unit, onCustomerClick: (Long) -> Unit)
    @Composable fun Reports(onNavigateUp: () -> Unit, onViewDayTransactions: (Long) -> Unit)
    @Composable fun PaymentMethods(onNavigateUp: () -> Unit)
    @Composable fun CashBoxes(onNavigateUp: () -> Unit)

    @Composable fun Settings(
        onNavigateUp: () -> Unit,
        onNavigateToPaymentMethods: () -> Unit,
        onNavigateToCashBoxes: () -> Unit,
        onNavigateToChat: () -> Unit,
        onNavigateToBackup: () -> Unit,
    )

    @Composable fun Backup(onNavigateUp: () -> Unit)
    @Composable fun Sessions(onNavigateUp: () -> Unit)
    @Composable fun Chat(onNavigateUp: () -> Unit)
    @Composable fun DayTransactions(dateMillis: Long, onNavigateUp: () -> Unit, onTransactionClick: (Long) -> Unit)

    @Composable fun Inventory(
        onNavigateUp: () -> Unit,
        onProductClick: (String) -> Unit,
        onAddProduct: (barcode: String?) -> Unit,
        onInventorySession: () -> Unit,
        onStockReports: () -> Unit,
        initialFilter: StockFilter?,
        onInitialFilterApplied: () -> Unit,
    )

    @Composable fun AddEditProduct(productId: String?, initialBarcode: String?, onNavigateUp: () -> Unit)
    @Composable fun ProductDetail(productId: String, onNavigateUp: () -> Unit, onEdit: (String) -> Unit)
    @Composable fun InventorySession(onNavigateUp: () -> Unit)
    @Composable fun StockReports(onNavigateUp: () -> Unit)

    /** [onConfirm] receives the edited lines as the same JSON that [existingLinesJson] uses. */
    @Composable fun InvoiceItems(
        customerName: String,
        existingLinesJson: String?,
        onNavigateUp: () -> Unit,
        onConfirm: (linesJson: String) -> Unit,
    )

    @Composable fun ReturnProcess(transactionId: Long, onNavigateUp: () -> Unit, onReturnSuccess: () -> Unit)
    @Composable fun EmployeeManagement(onNavigateUp: () -> Unit)
}
