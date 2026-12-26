package com.trader.salesmanager.ui.inventory.session

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.ModernSearchBar
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.panelItems
import kotlin.math.abs
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.InventorySession
import com.trader.core.domain.model.InventorySessionItem
import com.trader.salesmanager.ui.theme.appColors
import java.util.Date

@Composable
fun InventorySessionScreen(
    onNavigateUp: () -> Unit,
    viewModel: InventorySessionViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val items by viewModel.sessionItems.collectAsStateWithLifecycle()

    var showFinishDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showCancelDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var editingItem by remember {
        mutableStateOf<InventorySessionItem?>(null)
    }

    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = {
                showFinishDialog = false
            },
            icon = {
                Icon(Icons.Rounded.Inventory2, null, tint = appColors.brand)
            },
            title = {
                Text("إنهاء الجرد", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("سيتم تطبيق التعديلات على المخزن:")
                    Surface(shape = RoundedCornerShape(12.dp), color = appColors.brand.copy(0.08f)) {
                        Row(Modifier
                            .fillMaxWidth()
                            .padding(12.dp), Arrangement.SpaceEvenly) {
                            StatItem("${viewModel.countedItems}", "تم عدّه", appColors.brand)
                            StatItem(
                                "${viewModel.totalItems - viewModel.countedItems}",
                                "لم يُعدّ",
                                appColors.textSubtle
                            )
                            StatItem("${viewModel.adjustmentsCount}", "تعديل", appColors.warning)
                        }
                    }
                    if (viewModel.totalItems - viewModel.countedItems > 0)
                        Text(
                            "الأصناف غير المعدودة لن يتم تعديل كمياتها.",
                            style = MaterialTheme.typography.bodySmall, color = appColors.warning
                        )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.finishSession(); showFinishDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill),
                    enabled = !state.isFinishing
                ) {
                    if (state.isFinishing) CircularProgressIndicator(
                        Modifier.size(16.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    else Text("تطبيق وإنهاء")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showFinishDialog = false
                }) {
                    Text("إلغاء")
                }
            },
            shape = RoundedCornerShape(12.dp)
        )
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = {
                showCancelDialog = false
            },
            icon = {
                Icon(Icons.Rounded.Cancel, null, tint = appColors.owed)
            },
            title = {
                Text("إلغاء الجرد", fontWeight = FontWeight.Bold)
            },
            text = {
                Text("سيتم إلغاء جلسة الجرد الحالية دون تطبيق أي تغييرات.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.cancelSession(); showCancelDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.owedFill)
                ) {
                    Text("إلغاء الجرد")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showCancelDialog = false
                }) {
                    Text("رجوع")
                }
            },
            shape = RoundedCornerShape(12.dp)
        )
    }

    editingItem?.let { item ->
        CountInputDialog(
            item = item,
            onConfirm = { qty ->
                viewModel.updateItemCount(item, qty); editingItem = null
            },
            onClear = {
                viewModel.clearItemCount(item); editingItem = null
            },
            onDismiss = {
                editingItem = null
            }
        )
    }

    val isCounting = state.activeSession != null
    val short = LocalShortWindow.current
    val action = @Composable { modifier: Modifier ->
        if (isCounting) {
            PrimaryButton(if (short) "إنهاء الجرد" else "إنهاء الجرد وتطبيق التعديلات", { showFinishDialog = true }, modifier, enabled = !state.isFinishing)
        } else {
            PrimaryButton("بدء جرد جديد", viewModel::startNewSession, modifier)
        }
    }
    val find = @Composable { modifier: Modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            ModernSearchBar(state.searchQuery, viewModel::setSearch, Modifier.weight(1f), "بحث بالاسم...")
            IconButton(onClick = viewModel::togglePendingOnly) {
                Icon(
                    Icons.Rounded.FilterList, if (state.showOnlyPending) "عرض جميع الأصناف" else "عرض غير المعدود فقط",
                    tint = if (state.showOnlyPending) appColors.brand else appColors.textSecondary
                )
            }
        }
    }
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("جرد المخزون", onNavigateUp = onNavigateUp, field = find.takeIf { isCounting && short }) {
                if (short && !state.isLoading) action(Modifier.padding(horizontal = 8.dp))
                if (isCounting) {
                    IconButton(onClick = { showCancelDialog = true }) { Icon(Icons.Rounded.Cancel, "إلغاء الجرد", tint = appColors.owed) }
                }
            }
        },
        bottomBar = {
            if (!state.isLoading && !short) BottomActionBar { action(Modifier.fillMaxWidth()) }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = appColors.brand)
                !isCounting -> NoActiveSession(state.pastSessions)
                else -> Column {
                    CountProgress(viewModel.countedItems, viewModel.totalItems, viewModel.progressPercent)
                    if (!short) find(Modifier.padding(horizontal = 16.dp))
                    CountList(items, state.searchQuery, state.showOnlyPending) { editingItem = it }
                }
            }
        }
    }
}

@Composable
private fun CountProgress(counted: Int, total: Int, share: Float) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text("التقدم: $counted / $total", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
        }
        LinearProgressIndicator(
            progress = { share }, modifier = Modifier.fillMaxWidth().height(8.dp), color = appColors.brand, trackColor = appColors.brandSoft
        )
    }
}

@Composable
private fun CountList(items: List<InventorySessionItem>, query: String, onlyPending: Boolean, onEdit: (InventorySessionItem) -> Unit) {
    val shown = items.filter {
        (query.isEmpty() || it.productName.contains(query, ignoreCase = true)) && (!onlyPending || it.actualQuantity == null)
    }
    if (onlyPending && shown.isEmpty()) {
        val allCounted = items.none { it.actualQuantity == null }
        EmptyState(
            if (allCounted) Icons.Rounded.CheckCircle else Icons.Rounded.Search,
            if (allCounted) "جميع الأصناف تم عدّها ✅" else "لا توجد أصناف مطابقة للبحث", ""
        )
        return
    }
    val products = shown.groupBy { it.productName }.toList()
    val columns = listColumns
    if (columns > 1) {
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Fixed(columns), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalItemSpacing = 10.dp, horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(products, key = { it.first }) { (name, units) ->
                Panel(title = name) {
                    units.forEachIndexed { index, item ->
                        if (index > 0) RowDivider()
                        CountRow(item) { onEdit(item) }
                    }
                }
            }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        products.forEach { (name, units) ->
            item(key = "header_$name") {
                Text(name, Modifier.padding(top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall, color = appColors.textSecondary)
            }
            panelItems(units, key = { "${it.productId}_${it.unitId}" }) { item -> CountRow(item) { onEdit(item) } }
        }
    }
}

@Composable
private fun CountRow(item: InventorySessionItem, onClick: () -> Unit) {
    val actual = item.actualQuantity
    val differs = actual != null && abs(item.difference) > 0.001
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.unitLabel, style = MaterialTheme.typography.titleSmall)
            Text("النظام: ${formatQty(item.systemQuantity)}", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        }
        if (actual == null) {
            Tag("لم يُعدّ", appColors.textSecondary, appColors.surfaceVariant)
        } else {
            if (differs) Tag("${if (item.difference > 0) "+" else ""}${formatQty(item.difference)}", appColors.warning, appColors.warningSoft)
            Text("الفعلي: ${formatQty(actual)}", style = MaterialTheme.typography.titleSmall)
        }
        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp), tint = appColors.textSubtle)
    }
}

@Composable
private fun CountInputDialog(
    item: InventorySessionItem,
    onConfirm: (Double) -> Unit, onClear: () -> Unit, onDismiss: () -> Unit
) {
    var input by remember {
        mutableStateOf(item.actualQuantity?.let {
            formatQty(it)
        } ?: "")
    }
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(12.dp),
        icon = {
            Icon(Icons.Rounded.Calculate, null, tint = appColors.brand)
        },
        title = {
            Column {
                Text(item.productName, fontWeight = FontWeight.Bold)
                Text(
                    item.unitLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors.textSubtle
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(appColors.cardBackgroundVariant)
                        .padding(10.dp),
                    Arrangement.SpaceBetween
                ) {
                    Text(
                        "كمية النظام:",
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textSecondary
                    )
                    Text(
                        formatQty(item.systemQuantity),
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = input, onValueChange = {
                        input = it
                    },
                    label = {
                        Text("الكمية الفعلية")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                input.toDoubleOrNull()?.let { qty ->
                    val diff = qty - item.systemQuantity
                    val hasDiff = abs(diff) > 0.001
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (hasDiff) appColors.warning.copy(0.1f) else appColors.brand.copy(0.1f)
                    ) {
                        Row(Modifier
                            .fillMaxWidth()
                            .padding(10.dp), Arrangement.SpaceBetween) {
                            Text("الفرق:", style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (hasDiff) "${if (diff > 0) "+" else ""}${formatQty(diff)}" else "لا يوجد فرق ✓",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    !hasDiff -> appColors.brand; diff > 0 -> appColors.brand; else -> appColors.owed
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    input.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }?.let {
                        onConfirm(it)
                    }
                },
                enabled = input.toDoubleOrNull()?.let { it.isFinite() && it >= 0 } == true,
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) {
                Text("تأكيد")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.actualQuantity != null)
                    TextButton(onClick = onClear) {
                        Text("مسح العدّ", color = appColors.owed)
                    }
                OutlinedButton(onClick = onDismiss) {
                    Text("إلغاء")
                }
            }
        }
    )
}

@Composable
private fun NoActiveSession(pastSessions: List<InventorySession>) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        item {
            EmptyState(Icons.Rounded.Inventory2, "لا توجد جلسة جرد نشطة", "ابدأ جلسة جرد جديدة لمطابقة الكميات الفعلية مع النظام")
        }
        if (pastSessions.isNotEmpty()) {
            item { Text("جلسات سابقة", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium) }
            panelItems(pastSessions, key = { it.id }) { session ->
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            AppNumberFormat.formatDate("dd/MM/yyyy - hh:mm a", Date(session.startedAt)), style = MaterialTheme.typography.titleSmall
                        )
                        Text("${session.totalAdjustments} تعديل", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                    }
                    Tag("مكتمل", appColors.brand, appColors.brandSoft)
                }
            }
        }
    }
}

@Composable
private fun StatItem(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = color
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = color.copy(0.7f))
    }
}

private fun formatQty(qty: Double): String =
    if (qty == qty.toLong().toDouble()) qty.toLong().toString()
    else AppNumberFormat.number(qty, "%.3f").trimEnd('0').trimEnd('.')
