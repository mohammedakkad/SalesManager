package com.trader.salesmanager.ui.transactions.addedit

import androidx.compose.runtime.Composable
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/** The shared sale form with the app's payment methods. */
@Composable
fun AddEditTransactionScreen(
    transactionId: Long?,
    preselectedCustomerId: Long?,
    onNavigateUp: () -> Unit,
    onNavigateToInvoiceItems: (customerName: String, existingLinesJson: String?) -> Unit = { _, _ -> },
    viewModel: AddEditTransactionViewModel = koinViewModel()
) = AddEditTransactionContent(
    transactionId = transactionId,
    preselectedCustomerId = preselectedCustomerId,
    onNavigateUp = onNavigateUp,
    onNavigateToInvoiceItems = onNavigateToInvoiceItems,
    viewModel = viewModel,
    paymentMethods = koinInject()
)
