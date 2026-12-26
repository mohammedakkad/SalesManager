package com.trader.salesmanager.ui.inventory.reports

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Box
import com.trader.salesmanager.ui.components.listTop
import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.components.SummaryAndList
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.SegmentedChoice
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.FactRow
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.BigAmount
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.panelItems
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.model.UnitType
import com.trader.salesmanager.ui.theme.appColors

@Composable
fun StockReportsScreen(
    onNavigateUp: () -> Unit,
    viewModel: StockReportsViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("تقارير المخزن والكاش", onNavigateUp = onNavigateUp, field = {
                SegmentedChoice(listOf(0 to "المخزن", 1 to "الكاش", 2 to "تنبيهات"), selectedTab, { selectedTab = it }, it)
            })
        }
    ) { padding ->
        Box(Modifier.padding(padding).padding(top = listTop)) {
            when (selectedTab) {
                0 -> StockTab(state)
                1 -> CashTab(state.cashSummary)
                2 -> {
                    val columns = listColumns
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) { alerts(state, columns) }
                }
            }
        }
    }
}

@Composable
private fun StockTab(state: StockReportsUiState) = SummaryAndList({
    Column {
        Figure("قيمة المخزن الإجمالية", state.totalProductsValue)
        Panel(Modifier.padding(bottom = 16.dp)) {
            FactRow("وحدة مخزنة", "${state.stockItems.size}")
            RowDivider()
            FactRow("نقص مخزون", "${state.lowStockItems.size}", valueColor = if (state.lowStockItems.isEmpty()) appColors.textPrimary else appColors.warning)
            RowDivider()
            FactRow("نفد المخزون", "${state.outOfStockItems.size}", valueColor = if (state.outOfStockItems.isEmpty()) appColors.textPrimary else appColors.owed)
        }
    }
}) {
    if (state.stockItems.isNotEmpty()) {
        item { ListTitle("تفاصيل المخزن") }
        panelItems(state.stockItems, key = { it.unitId }) { StockItemRow(it) }
    }
}

@Composable
private fun CashTab(cash: CashSummary) = SummaryAndList({ Figure("إجمالي الكاش المحصّل", cash.totalCash) }) {
    item {
        Panel(title = "تفصيل الكاش") {
            FactRow("اليوم", money(cash.todayCash))
            RowDivider()
            FactRow("الأسبوع الماضي", money(cash.weekCash))
            RowDivider()
            FactRow("آخر 30 يوم", money(cash.monthCash))
            RowDivider()
            FactRow("إجمالي الديون غير المسددة", money(cash.totalDebt), valueColor = appColors.owed)
        }
    }
}

private fun LazyListScope.alerts(state: StockReportsUiState, columns: Int) {
    if (state.outOfStockItems.isEmpty() && state.lowStockItems.isEmpty()) {
        item { EmptyState(Icons.Rounded.CheckCircle, "كل الأصناف بكميات كافية ✅", "") }
        return
    }
    if (state.outOfStockItems.isNotEmpty()) {
        item { ListTitle("نفد من المخزون", "${state.outOfStockItems.size} صنف") }
        panelItems(state.outOfStockItems, key = { "out_${it.product.id}" }, columns) { AlertRow(it, appColors.owed) }
        item { Spacer(Modifier.height(16.dp)) }
    }
    if (state.lowStockItems.isNotEmpty()) {
        item { ListTitle("كمية منخفضة", "${state.lowStockItems.size} صنف") }
        panelItems(state.lowStockItems, key = { "low_${it.product.id}" }, columns) { AlertRow(it, appColors.warning) }
    }
}

private fun money(value: Double) = "₪${AppNumberFormat.number(value, "%,.2f")}"

@Composable
private fun Figure(label: String, value: Double) {
    Column(Modifier.padding(bottom = 16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        BigAmount(value)
    }
}

@Composable
private fun ListTitle(title: String, count: String = "") {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(count, style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
    }
}

@Composable
private fun StockItemRow(item: StockReportItem) {
    val quantity = when (item.unitType) {
        UnitType.WEIGHT -> "${AppNumberFormat.number(item.currentQty, "%.3f").trimEnd('0').trimEnd('.')} كجم"
        else -> "${item.currentQty.toInt()}"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.productName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.unitLabel, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        }
        Text(quantity, style = MaterialTheme.typography.titleMedium, color = if (item.currentQty <= 0) appColors.owed else appColors.textPrimary)
    }
}

@Composable
private fun AlertRow(product: ProductWithUnits, color: Color) {
    val quantities = product.units.joinToString("، ") { unit ->
        val quantity = unit.quantityInStock
        "${unit.unitLabel}: ${if (quantity == quantity.toLong().toDouble()) quantity.toLong().toString() else AppNumberFormat.number(quantity, "%.2f")}"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(product.product.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text(quantities, style = MaterialTheme.typography.titleSmall, color = color)
    }
}
