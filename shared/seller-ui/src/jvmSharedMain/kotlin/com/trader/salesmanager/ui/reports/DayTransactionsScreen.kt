package com.trader.salesmanager.ui.reports

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import com.trader.salesmanager.ui.components.listTop
import com.trader.salesmanager.ui.components.SummaryAndList
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.ModernSearchBar
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.BigAmount
import com.trader.salesmanager.ui.components.MoneySplitBar
import com.trader.salesmanager.ui.components.SaleRow
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.panelItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.RowScope
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_filter
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.salesmanager.ui.theme.appColors
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayTransactionsScreen(
    dateMillis: Long,
    onNavigateUp: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    viewModel: DayTransactionsViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dateLabel = remember(dateMillis) {
        AppNumberFormat.formatDate("EEEE، d MMMM yyyy", Date(dateMillis))
    }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    if (showFilterSheet) {
        FilterBottomSheet(
            state = state,
            onDismiss = { showFilterSheet = false },
            onSetPaid = viewModel::setFilterPaid,
            onSetMethod = viewModel::setMethod
        )
    }

    val hasFilter = state.filterPaid != null || state.filterPaymentMethod.isNotEmpty()
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(
                "عمليات اليوم", subtitle = dateLabel, onNavigateUp = onNavigateUp,
                field = { ModernSearchBar(state.query, viewModel::setQuery, it, "بحث بالاسم أو رقم الهاتف...") }
            ) {
                IconButton(onClick = { showFilterSheet = true }) {
                    BadgedBox(badge = { if (hasFilter) Badge(containerColor = appColors.brand) }) {
                        Icon(Icons.Rounded.Tune, stringResource(Res.string.cd_filter), tint = appColors.textPrimary)
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).padding(top = listTop)) {
            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = appColors.brand) }
                state.filtered.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    EmptyState(Icons.Rounded.SearchOff, if (state.query.isNotEmpty()) "لا توجد نتائج للبحث" else "لا توجد عمليات في هذا اليوم", "")
                }
                else -> SummaryAndList({
                    Column(Modifier.padding(bottom = 16.dp)) {
                        Text("${state.filtered.size} عملية", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                        BigAmount(state.totalAmount)
                        MoneySplitBar(state.paidAmount, state.unpaidAmount, Modifier.padding(top = 8.dp))
                    }
                }) {
                    panelItems(state.filtered, key = { it.id }) { sale ->
                        SaleRow(
                            sale.customerName, listOf(sale.paymentMethodName, sale.note).filter(String::isNotEmpty).joinToString(" — "),
                            sale.amount, sale.isPaid, { onTransactionClick(sale.id) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterBottomSheet(
    state: DayTxUiState,
    onDismiss: () -> Unit,
    onSetPaid: (Boolean?) -> Unit,
    onSetMethod: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = appColors.cardBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    "الفلاتر",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (state.filterPaid != null || state.filterPaymentMethod.isNotEmpty()) {
                    TextButton(onClick = { onSetPaid(null); onSetMethod("") }) {
                        Text(
                            "مسح الكل",
                            color = appColors.owed,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            FilterGroup("حالة الدفع") {
                listOf(null to "الكل", true to "مدفوع", false to "غير مدفوع").forEach { (value, label) ->
                    FilterChip(state.filterPaid == value, { onSetPaid(value) }, { Text(label) })
                }
            }
            if (state.paymentMethods.isNotEmpty()) {
                FilterGroup("طريقة الدفع") {
                    FilterChip(state.filterPaymentMethod.isEmpty(), { onSetMethod("") }, { Text("الكل") })
                    state.paymentMethods.forEach { method ->
                        FilterChip(state.filterPaymentMethod == method, { onSetMethod(method) }, { Text(method) })
                    }
                }
            }
            PrimaryButton("تطبيق", onDismiss, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FilterGroup(title: String, chips: @Composable RowScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, color = appColors.textSecondary)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = chips)
    }
}
