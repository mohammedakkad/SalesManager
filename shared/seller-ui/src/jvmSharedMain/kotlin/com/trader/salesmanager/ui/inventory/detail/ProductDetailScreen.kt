package com.trader.salesmanager.ui.inventory.detail

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.BoxWithConstraints
import com.trader.salesmanager.ui.components.TwoPanes
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.FactRow
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.SecondaryButton
import kotlinx.coroutines.flow.Flow
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.MovementType
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.StockMovement
import com.trader.core.domain.model.UnitType
import com.trader.salesmanager.ui.theme.appColors
import java.util.Date

@Composable
fun ProductDetailScreen(
    productId: String,
    onNavigateUp: () -> Unit,
    onEdit: (String) -> Unit,
    viewModel: ProductDetailViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var expandedUnit by rememberSaveable { mutableStateOf<String?>(null) }

    // Dialog حذف
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            icon = { Icon(Icons.Rounded.DeleteForever, null, tint = appColors.owed) },
            title = { Text("حذف الصنف", fontWeight = FontWeight.Bold) },
            text = { Text("سيتم حذف الصنف \"${state.product?.product?.name}\" وكل وحداته نهائياً.") },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteProduct { onNavigateUp() } },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.owedFill)
                ) { Text("حذف") }
            },
            dismissButton = { OutlinedButton(onClick = { showDelete = false }) { Text("إلغاء") } },
            shape = RoundedCornerShape(12.dp)
        )
    }

    // Dialog تعديل يدوي
    val adj = state.adjustState
    if (adj.show) {
        AlertDialog(
            onDismissRequest = viewModel::dismissAdjust,
            shape = RoundedCornerShape(12.dp),
            icon = {
                Icon(
                    if (adj.isAdd) Icons.Rounded.AddCircle else Icons.Rounded.RemoveCircle,
                    null, tint = if (adj.isAdd) appColors.brand else appColors.owed
                )
            },
            title = {
                Text(
                    "${if (adj.isAdd) "إضافة" else "خصم"} من ${adj.unitLabel}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = adj.quantity,
                        onValueChange = viewModel::setAdjustQty,
                        label = { Text("الكمية") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adj.note,
                        onValueChange = viewModel::setAdjustNote,
                        label = { Text("ملاحظة (اختياري)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    adj.error?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::applyAdjust,
                    enabled = adj.quantity.toDoubleOrNull()?.let { it.isFinite() && it > 0 } == true && !state.isSaving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (adj.isAdd) appColors.brandFill else appColors.owedFill
                    )
                ) { Text("تطبيق") }
            },
            dismissButton = {
                OutlinedButton(onClick = viewModel::dismissAdjust) { Text("إلغاء") }
            }
        )
    }

    val p = state.product
    if (p == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            CircularProgressIndicator(color = appColors.brand)
        }
        return
    }

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(p.product.name, subtitle = p.product.category.ifEmpty { null }, onNavigateUp = onNavigateUp) {
                IconButton(onClick = { onEdit(productId) }) { Icon(Icons.Rounded.Edit, "تعديل الصنف", tint = appColors.brand) }
                IconButton(onClick = { showDelete = true }) { Icon(Icons.Rounded.Delete, "حذف الصنف", tint = appColors.owed) }
            }
        }
    ) { padding ->
        val stock = @Composable { unit: ProductUnit ->
            UnitStock({ viewModel.showAdjust(unit, true) }, { viewModel.showAdjust(unit, false) }, viewModel.getMovementsForUnit(unit.id))
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            // Beside the units the stock of one of them is always open; on a phone it opens below its row.
            val beside = maxWidth >= TwoPanes
            val open = p.units.find { it.id == expandedUnit } ?: if (beside) p.defaultUnit else null
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    p.product.barcode?.let { Panel { FactRow("الباركود", it) } }
                    Panel(title = "الوحدات والمخزون") {
                        p.units.forEachIndexed { index, unit ->
                            if (index > 0) RowDivider()
                            val isOpen = unit.id == open?.id
                            UnitRow(unit, isOpen, beside) { expandedUnit = if (isOpen && !beside) null else unit.id }
                            if (!beside) AnimatedVisibility(isOpen) { stock(unit) }
                        }
                    }
                }
                if (beside && open != null) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                    Panel(title = "مخزون ${open.unitLabel}") { Box(Modifier.padding(top = 12.dp)) { key(open.id) { stock(open) } } }
                }
            }
        }
    }
}

@Composable
private fun UnitRow(unit: ProductUnit, isOpen: Boolean, opensBeside: Boolean, onClick: () -> Unit) {
    val isWeight = unit.unitType == UnitType.WEIGHT
    val quantity = if (isWeight) "${AppNumberFormat.number(unit.quantityInStock, "%.3f")} كجم" else "${unit.quantityInStock.toInt()} ${unit.unitLabel}"
    val threshold = if (isWeight) AppNumberFormat.number(unit.lowStockThreshold, "%.1f") else unit.lowStockThreshold.toInt().toString()

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 68.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(unit.unitLabel, style = MaterialTheme.typography.titleSmall)
                if (unit.isDefault) Tag("افتراضي", appColors.brand, appColors.brandSoft)
            }
            val carton = unit.itemsPerCarton?.takeIf { unit.unitType == UnitType.CARTON }?.let { "$it قطعة/كرتون" }
            Text(
                listOfNotNull(carton, "تنبيه عند $threshold").joinToString("، "),
                style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
            )
        }
        when {
            unit.quantityInStock <= 0 -> Tag("نفد", appColors.owed, appColors.owedSoft)
            unit.quantityInStock <= unit.lowStockThreshold -> Tag("نقص", appColors.warning, appColors.warningSoft)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(quantity, style = MaterialTheme.typography.titleMedium)
            Text("₪${AppNumberFormat.number(unit.price, "%.2f")}", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        }
        Icon(
            when {
                opensBeside -> Icons.AutoMirrored.Rounded.KeyboardArrowRight
                isOpen -> Icons.Rounded.ExpandLess
                else -> Icons.Rounded.ExpandMore
            },
            null, tint = if (opensBeside && isOpen) appColors.brand else appColors.textSubtle
        )
    }
}

/** What changes the stock of a unit, and what has changed it so far. */
@Composable
private fun UnitStock(onAdd: () -> Unit, onDeduct: () -> Unit, movementsFlow: Flow<List<StockMovement>>) {
    val movements by movementsFlow.collectAsStateWithLifecycle(emptyList())
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("إضافة", Icons.Rounded.Add, onAdd, Modifier.weight(1f))
            SecondaryButton("خصم", Icons.Rounded.Remove, onDeduct, Modifier.weight(1f))
        }
        if (movements.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(appColors.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("سجل الحركات", style = MaterialTheme.typography.labelLarge, color = appColors.textSecondary)
                movements.take(10).forEachIndexed { index, movement ->
                    if (index > 0) RowDivider()
                    MovementRow(movement)
                }
                if (movements.size > 10) {
                    Text("+ ${movements.size - 10} حركة أخرى", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun MovementRow(mov: StockMovement) {
    val kind = when (mov.movementType) {
        MovementType.SALE_OUT -> "بيع"
        MovementType.RETURN_IN -> "إرجاع"
        MovementType.MANUAL_IN -> "إضافة يدوية"
        MovementType.MANUAL_OUT -> "خصم يدوي"
        MovementType.INVENTORY_ADJUST -> "تعديل جرد"
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(kind, style = MaterialTheme.typography.titleSmall)
            if (mov.note.isNotEmpty()) Text(mov.note, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
            Text(
                AppNumberFormat.formatDate("dd/MM hh:mm a", Date(mov.createdAt)),
                style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                "${if (mov.quantity > 0) "+" else ""}${AppNumberFormat.number(mov.quantity, "%.2f")}",
                style = MaterialTheme.typography.titleSmall, color = if (mov.quantity > 0) appColors.brand else appColors.textPrimary
            )
            Text(
                "من ${AppNumberFormat.number(mov.quantityBefore, "%.2f")} إلى ${AppNumberFormat.number(mov.quantityAfter, "%.2f")}",
                style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
            )
        }
    }
}
