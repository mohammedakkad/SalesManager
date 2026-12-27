package com.trader.salesmanager.ui.home

import com.trader.salesmanager.ui.components.TwoPanes
import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.FabRoom
import com.trader.salesmanager.ui.components.AddFab
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.Transaction
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_new_transaction
import com.trader.salesmanager.ui.components.BigAmount
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.MoneySplitBar
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.SaleRow
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.free.FreeUseLine
import com.trader.salesmanager.ui.free.LocalPlan
import com.trader.salesmanager.ui.theme.appColors
import java.util.Date
import org.jetbrains.compose.resources.stringResource

@Composable
fun HomeScreen(
    onNavigateToTransactions: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToChat: () -> Unit,
    onAddTransaction: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    onCustomerClick: (Long) -> Unit,
    viewModel: HomeViewModel,
    syncViewModel: SyncStatusViewModel
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()
    // A new support message changes its badge and nothing else on the page.
    val uiState by remember(state) { derivedStateOf { state.value.copy(unreadChatCount = 0) } }
    val unread = remember(state) { derivedStateOf { state.value.unreadChatCount } }
    val hasUnread by remember(state) { derivedStateOf { state.value.unreadChatCount > 0 } }
    val syncState by syncViewModel.syncState.collectAsStateWithLifecycle()
    val unsyncedItems by syncViewModel.unsyncedItems.collectAsStateWithLifecycle()
    var showSyncSheet by rememberSaveable { mutableStateOf(false) }
    val besideNavigation = LocalWideLayout.current
    val short = LocalShortWindow.current
    val plan = LocalPlan.current

    if (showSyncSheet) {
        SyncStatusBottomSheet(
            syncState = syncState,
            unsyncedItems = unsyncedItems,
            onDismiss = { showSyncSheet = false },
            onRetrySync = { syncViewModel.retrySync() },
            onReviewed = { syncViewModel.markReviewed() }
        )
    }

    val scroll = rememberScrollState()
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(if (besideNavigation) "الرئيسية" else "مدير المبيعات", actions = {
                if (plan.syncs) SyncStatusIconButton(syncState = syncState, onClick = { showSyncSheet = true })
                if (!plan.isFree && (!besideNavigation || short) || hasUnread) SupportButton({ unread.value }, onNavigateToChat)
                if (!besideNavigation) {
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Rounded.Settings, "الإعدادات", tint = appColors.textSecondary)
                    }
                }
            })
        },
        floatingActionButton = {
            AddFab("عملية جديدة", onAddTransaction, description = stringResource(Res.string.cd_new_transaction)) { !scroll.canScrollBackward || scroll.lastScrolledBackward }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(Modifier.widthIn(max = 1200.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                val twoColumns = maxWidth >= TwoPanes
                val dashboard = uiState.dashboard
                val recent = @Composable { RecentSales(uiState.recentTransactions, onNavigateToTransactions, onTransactionClick) }
                Column(Modifier.padding(bottom = if (besideNavigation) 24.dp else FabRoom), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val today = @Composable {
                        Column {
                            Text("إجمالي اليوم", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                            BigAmount(uiState.todayTotal)
                            MoneySplitBar(uiState.todayPaid, uiState.todayUnpaid, Modifier.padding(top = 10.dp))
                        }
                    }
                    val todayBeside = short && twoColumns // the second column starts at the top of the page
                    FreeUseLine()
                    if (!todayBeside) today()
                    if (twoColumns) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1.5f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                if (todayBeside) today()
                                recent()
                                SalesChartCard(dashboard.lastSevenDaysSales)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                TopIndicatorsRow(dashboard.todaySales, dashboard.todayInvoiceCount, dashboard.totalOutstandingDebt)
                                TopDebtorsCard(dashboard.topDebtorCustomers, onCustomerClick)
                                TopProductsCard(dashboard.topSellingProducts)
                            }
                        }
                    } else {
                        TopIndicatorsRow(dashboard.todaySales, dashboard.todayInvoiceCount, dashboard.totalOutstandingDebt)
                        recent()
                        TopDebtorsCard(dashboard.topDebtorCustomers, onCustomerClick)
                        SalesChartCard(dashboard.lastSevenDaysSales)
                        TopProductsCard(dashboard.topSellingProducts)
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportButton(unread: () -> Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        BadgedBox(badge = {
            val count = unread()
            if (count > 0) {
                Badge(containerColor = appColors.owedFill, contentColor = Color.White) { Text(if (count > 99) "99+" else "$count") }
            }
        }) { Icon(Icons.Rounded.Forum, "الدعم الفني", tint = appColors.textSecondary) }
    }
}

@Composable
private fun RecentSales(sales: List<Transaction>, onShowAll: () -> Unit, onOpen: (Long) -> Unit) {
    if (sales.isEmpty()) return
    Panel(title = "آخر العمليات", trailing = {
        TextButton(onClick = onShowAll) { Text("عرض الكل") }
    }) {
        sales.forEachIndexed { index, sale ->
            if (index > 0) RowDivider()
            SaleRow(sale.customerName.ifEmpty { "—" }, formatTxDate(sale.date), sale.amount, sale.isPaid, { onOpen(sale.id) })
        }
    }
}

private fun formatTxDate(millis: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - millis
    return when {
        diff < 60_000L -> "الآن"
        diff < 3_600_000L -> "قبل ${AppNumberFormat.number(diff / 60_000, "%d")} د"
        diff < 86_400_000L -> "قبل ${AppNumberFormat.number(diff / 3_600_000, "%d")} س"
        else -> AppNumberFormat.formatDate("dd/MM", Date(millis))
    }
}
