package com.trader.salesmanager.ui.transactions.list

import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.listTop
import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.free.LocalPlan
import androidx.compose.foundation.lazy.rememberLazyListState
import com.trader.salesmanager.ui.components.FabRoom
import com.trader.salesmanager.ui.components.AddFab
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.SyncStatus
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.model.TransactionReturnStatus
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_new_transaction
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.SegmentedChoice
import com.trader.salesmanager.ui.components.StatusChip
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.panelItems
import com.trader.salesmanager.ui.theme.appColors
import com.trader.core.util.DateUtils.toDateString
import org.jetbrains.compose.resources.stringResource

@Composable
fun TransactionsScreen(
    onNavigateUp: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    onAddTransaction: () -> Unit,
    viewModel: TransactionsViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val list = rememberLazyListState()
    val columns = listColumns
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("العمليات", subtitle = "${uiState.transactions.size} عملية", onNavigateUp = onNavigateUp, field = {
                SegmentedChoice(
                    listOf(null to "الكل", true to "مدفوع", false to "غير مدفوع"), uiState.filterPaid, viewModel::setFilter, it.widthIn(max = 480.dp)
                )
            })
        },
        floatingActionButton = {
            AddFab("عملية جديدة", onAddTransaction, description = stringResource(Res.string.cd_new_transaction)) { !list.canScrollBackward || list.lastScrolledBackward }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.transactions.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(Icons.Rounded.Receipt, "لا توجد عمليات", "ستظهر هنا كل عملية تسجّلها")
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 16.dp, top = listTop, end = 16.dp, bottom = FabRoom)) {
                    panelItems(uiState.transactions, key = { it.id }, columns) { sale -> TransactionRow(sale) { onTransactionClick(sale.id) } }
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(tx: Transaction, onClick: () -> Unit) {
    val fullReturn = tx.returnStatus == TransactionReturnStatus.FULLY_RETURNED
    val partReturn = tx.returnStatus == TransactionReturnStatus.PARTIALLY_RETURNED

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                tx.customerName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (fullReturn) appColors.textSubtle else appColors.textPrimary
            )
            val details = listOf(tx.date.toDateString(), tx.paymentMethodName).filter(String::isNotEmpty)
            for (line in if (LocalShortWindow.current) listOf(details.joinToString("، ")) else details) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (tx.syncStatus == SyncStatus.PENDING && LocalPlan.current.syncs) Tag("جاري المزامنة", appColors.warning, appColors.warningSoft)
            when {
                fullReturn -> Tag("↩ مرتجع", appColors.textSecondary, appColors.surfaceVariant)
                partReturn -> Tag("↩ جزئي", appColors.textSecondary, appColors.surfaceVariant)
                else -> StatusChip(isPaid = tx.isPaid)
            }
        }
        Column(Modifier.widthIn(min = 88.dp)) {
            if ((fullReturn || partReturn) && tx.amountChanged) {
                Text(
                    "₪${AppNumberFormat.number(tx.originalAmount, "%.2f")}", style = MaterialTheme.typography.bodySmall,
                    color = appColors.textSubtle, textDecoration = TextDecoration.LineThrough
                )
            }
            Text(
                "₪${AppNumberFormat.number(tx.amount, "%.2f")}", style = MaterialTheme.typography.titleMedium, maxLines = 1,
                color = if (fullReturn) appColors.textSubtle else if (tx.isPaid) appColors.textPrimary else appColors.owed,
                textDecoration = if (fullReturn) TextDecoration.LineThrough else null
            )
        }
    }
}
