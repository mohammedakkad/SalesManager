package com.trader.salesmanager.ui.inventory.list

import androidx.compose.runtime.saveable.rememberSaveable
import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.free.PaidFeature
import com.trader.salesmanager.ui.free.LocalPlan
import androidx.compose.foundation.lazy.rememberLazyListState
import com.trader.salesmanager.ui.components.HeaderAdd
import com.trader.salesmanager.ui.components.FabRoom
import com.trader.salesmanager.ui.components.AddFab
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.ModernSearchBar
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.panelItems
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_scan_barcode
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.model.SyncStatus
import com.trader.core.domain.model.UnitType
import com.trader.salesmanager.ui.input.OnUsbScan
import com.trader.salesmanager.ui.scanner.BarcodeScanner
import com.trader.salesmanager.ui.theme.appColors

private const val ADD = "إضافة صنف"

/** The stock with its search and filters. Exporting it to a file belongs to the platform. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryListContent(
    onNavigateUp: () -> Unit,
    onProductClick: (String) -> Unit,
    onAddProduct: (barcode: String?) -> Unit,
    onInventorySession: () -> Unit,
    onStockReports: () -> Unit = {},
    showNavigateUp: Boolean = true,
    initialFilter: StockFilter? = null,
    onInitialFilterApplied: () -> Unit = {},
    viewModel: InventoryListViewModel,
    isExporting: Boolean,
    onExport: (List<ProductWithUnits>) -> Unit,
    barcodeScanner: BarcodeScanner?,
    messages: @Composable () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showScanner by rememberSaveable { mutableStateOf(false) }
    var showNewProduct by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(initialFilter) {
        initialFilter?.let {
            viewModel.setFilter(it)
            onInitialFilterApplied()
        }
    }

    // Dialog: باركود غير موجود
    showNewProduct?.let {
        barcode ->
        AlertDialog(
            onDismissRequest = {
                showNewProduct = null
            },
            icon = {
                Icon(Icons.Rounded.QrCodeScanner, null, tint = appColors.brand)
            },
            title = {
                Text("باركود غير موجود", fontWeight = FontWeight.Bold)
            },
            text = {
                Text("الباركود \"$barcode\" غير موجود في المخزن.\nهل تريد إضافة صنف جديد بهذا الباركود؟")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNewProduct = null; onAddProduct(barcode)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
                ) {
                    Text(ADD)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showNewProduct = null
                }) {
                    Text("إلغاء")
                }
            },
            shape = RoundedCornerShape(12.dp)
        )
    }

    val findProduct: (String) -> Unit = { barcode ->
        viewModel.onBarcodeScanned(barcode, onFound = onProductClick, onNotFound = { showNewProduct = barcode })
    }
    OnUsbScan(findProduct)
    if (showScanner && barcodeScanner != null) {
        barcodeScanner(
            {
                barcode ->
                showScanner = false
                findProduct(barcode)
            },
            {
                showScanner = false
            }
        )
        return
    }

    val list = rememberLazyListState()
    val columns = listColumns
    val short = LocalShortWindow.current
    val plan = LocalPlan.current
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(
                "المخزن", subtitle = if (short && plan.syncs) syncText(state.isOnline, state.pendingSyncCount) else null, onNavigateUp = onNavigateUp.takeIf { showNavigateUp && !LocalWideLayout.current },
                field = { ModernSearchBar(state.query, viewModel::setQuery, it, "بحث بالاسم أو الباركود...") }
            ) {
                if (barcodeScanner != null) HeaderAction(Icons.Rounded.QrCodeScanner, stringResource(Res.string.cd_scan_barcode)) { showScanner = true }
                HeaderAction(Icons.Rounded.BarChart, "تقارير المخزن", onStockReports)
                HeaderAction(Icons.Rounded.Inventory2, "جرد المخزون", onInventorySession)
                if (isExporting) {
                    Box(Modifier.size(48.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), color = appColors.brand, strokeWidth = 2.dp) }
                } else {
                    HeaderAction(Icons.Rounded.TableChart, "تصدير Excel") { plan.use(PaidFeature.EXPORT) { onExport(state.products) } }
                }
                HeaderAdd(ADD, { onAddProduct(null) }, tight = short)
            }
        },
        floatingActionButton = { AddFab(ADD, { onAddProduct(null) }) { !list.canScrollBackward || list.lastScrolledBackward } },
        snackbarHost = messages
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (plan.syncs && !short) OfflineSyncBanner(state.isOnline, state.pendingSyncCount)
            StockFilters(state, viewModel::setFilter)
            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = appColors.brand) }
                state.filtered.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    if (state.query.isNotEmpty()) EmptyState(Icons.Rounded.Search, "لا توجد نتائج", "جرّب اسمًا أو باركودًا آخر")
                    else EmptyState(Icons.Rounded.Inventory2, "المخزن فارغ", "أضف أصنافك الآن")
                }
                else -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = FabRoom)) {
                    panelItems(state.filtered, key = { it.product.id }, columns) { item -> ProductRow(item) { onProductClick(item.product.id) } }
                }
            }
        }
    }
}

@Composable
private fun HeaderAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, description, tint = appColors.textPrimary) }
}

/** The filters carry their own counts, so the numbers are not repeated beside them. */
@Composable
private fun StockFilters(state: InventoryListUiState, onSelect: (StockFilter) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = if (LocalShortWindow.current) 0.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StockFilter.entries.forEach { filter ->
            val label = when (filter) {
                StockFilter.ALL -> "الكل"
                StockFilter.LOW -> "نقص"
                StockFilter.OUT -> "نفد"
                StockFilter.ATTENTION -> "نقص أو نفد"
            }
            val count = when (filter) {
                StockFilter.ALL -> state.totalProducts
                StockFilter.LOW -> state.lowStockCount
                StockFilter.OUT -> state.outOfStockCount
                StockFilter.ATTENTION -> null
            }
            FilterChip(state.filter == filter, { onSelect(filter) }, { Text(label) }, trailingIcon = count?.let { { Text("$it") } })
        }
    }
}

private fun syncText(isOnline: Boolean, pending: Int): String? = when {
    !isOnline -> "بدون إنترنت"
    pending > 0 -> "جارٍ مزامنة $pending صنف..."
    else -> null
}

@Composable
private fun OfflineSyncBanner(isOnline: Boolean, pendingSyncCount: Int) {
    AnimatedVisibility(!isOnline || pendingSyncCount > 0) {
        Notice(
            if (!isOnline) "بدون إنترنت — بياناتك محفوظة محلياً" else syncText(isOnline, pendingSyncCount).orEmpty(),
            if (!isOnline) Icons.Rounded.WifiOff else Icons.Rounded.Sync,
            Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), warning = true
        )
    }
}

@Composable
private fun ProductRow(item: ProductWithUnits, onClick: () -> Unit) {
    // Nothing of this product has reached the server yet.
    val isPending = LocalPlan.current.syncs && item.units.isNotEmpty() && item.units.all { it.syncStatus == SyncStatus.PENDING }
    val stock = item.units.take(3).joinToString("، ") {
        val quantity = if (it.unitType == UnitType.WEIGHT) AppNumberFormat.number(it.quantityInStock, "%.2f") else "${it.quantityInStock.toInt()}"
        "$quantity ${it.unitLabel}"
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.product.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(item.product.category, stock).filter(String::isNotEmpty).joinToString(" — "),
                style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (isPending) Tag("محلي", appColors.warning, appColors.warningSoft)
        when {
            item.isOutOfStock -> Tag("نفد", appColors.owed, appColors.owedSoft)
            item.isLowStock -> Tag("نقص", appColors.warning, appColors.warningSoft)
            else -> Tag("متوفر", appColors.brand, appColors.brandSoft)
        }
        item.defaultUnit?.let {
            Text("₪${AppNumberFormat.number(it.price, "%.2f")}", Modifier.widthIn(min = 72.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
}
