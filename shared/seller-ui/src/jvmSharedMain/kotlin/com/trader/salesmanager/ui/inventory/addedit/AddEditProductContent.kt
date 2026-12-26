package com.trader.salesmanager.ui.inventory.addedit

import androidx.compose.runtime.saveable.rememberSaveable
import com.trader.salesmanager.ui.components.PageColumns
import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.components.SegmentedChoice
import com.trader.salesmanager.ui.components.Tag
import kotlin.math.abs
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.heightIn
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.OnUsbScan
import com.trader.salesmanager.ui.input.submitOnEnter
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_scan_barcode
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.UnitType
import com.trader.core.domain.model.WeightUnit
import com.trader.salesmanager.ui.scanner.BarcodeScanner
import com.trader.salesmanager.ui.theme.appColors

/** The form for a new product or an existing one, with its units and prices. */
@Composable
fun AddEditProductContent(
    productId: String?,
    initialBarcode: String?,
    onNavigateUp: () -> Unit,
    viewModel: AddEditProductViewModel,
    barcodeScanner: BarcodeScanner?
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showScanner by rememberSaveable {
        mutableStateOf(false)
    }

    LaunchedEffect(productId) {
        if (productId != null) viewModel.loadProduct(productId)
        else if (initialBarcode != null) viewModel.initWithBarcode(initialBarcode)
    }
    LaunchedEffect(state.savedSuccessfully) {
        if (state.savedSuccessfully) {
            kotlinx.coroutines.delay(300)
            onNavigateUp()
        }
    }

    OnUsbScan(viewModel::setBarcode)
    if (showScanner && barcodeScanner != null) {
        barcodeScanner(
            {
                barcode ->
                viewModel.setBarcode(barcode)
                showScanner = false
            },
            {
                showScanner = false
            }
        )
        return
    }

    val short = LocalShortWindow.current
    val save = @Composable { modifier: Modifier ->
        PrimaryButton(
            if (state.isEditing) "حفظ التعديلات" else "إضافة الصنف", viewModel::save, modifier, enabled = state.isValid, busy = state.isSaving
        )
    }
    val units = @Composable {
        state.units.forEachIndexed { index, unit ->
            Panel {
                UnitEditor(
                    unit = unit, index = index, canDelete = state.units.size > 1,
                    onUpdate = { viewModel.updateUnit(index, it) },
                    onUpdatePrice = { viewModel.updateUnitPrice(index, it) },
                    onUpdateCostPrice = { viewModel.updateUnitCostPrice(index, it) },
                    onUpdateQty = { viewModel.updateUnitQty(index, it) },
                    onUpdateLowStock = { viewModel.updateUnitLowStock(index, it) },
                    onDelete = { viewModel.removeUnit(index) },
                    onSetDefault = { viewModel.setDefaultUnit(index) }
                )
            }
        }
        SecondaryButton("إضافة وحدة أخرى", Icons.Rounded.Add, viewModel::addUnit, Modifier.fillMaxWidth())
    }
    Scaffold(
        modifier = Modifier.submitOnEnter(LocalComputerInput.current, state.isValid && !state.isSaving, viewModel::save).imePadding(),
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(if (state.isEditing) "تعديل صنف" else "إضافة صنف جديد", onNavigateUp = onNavigateUp) {
                if (short) save(Modifier.padding(horizontal = 8.dp))
            }
        },
        bottomBar = { if (!short) BottomActionBar { save(Modifier.fillMaxWidth()) } }
    ) { padding ->
        PageColumns(padding, second = { units() }) {
            state.error?.let { Notice(it, Icons.Rounded.ErrorOutline, warning = true) }
            Panel(title = "معلومات الصنف") {
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.name, onValueChange = viewModel::setName, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("اسم الصنف *") }, isError = state.name.isEmpty() && state.isSaving
                    )
                    OutlinedTextField(
                        value = state.category, onValueChange = viewModel::setCategory, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("الفئة (اختياري)") }, placeholder = { Text("مشروبات، مواد غذائية...") }
                    )
                    BarcodeField(state, viewModel::setBarcode, scan = barcodeScanner?.let { { showScanner = true } })
                }
            }
        }
    }
}

@Composable
private fun UnitEditor(
    unit: UnitDraft,
    index: Int,
    canDelete: Boolean,
    onUpdate: (UnitDraft) -> Unit,
    onUpdatePrice: (String) -> Unit,
    onUpdateCostPrice: (String) -> Unit,
    onUpdateQty: (String) -> Unit,
    onUpdateLowStock: (String) -> Unit,
    onDelete: () -> Unit,
    onSetDefault: () -> Unit
) {
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("وحدة ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (unit.isDefault) Tag("افتراضي", appColors.brand, appColors.brandSoft)
            else TextButton(onClick = onSetDefault) { Text("تعيين افتراضي") }
            if (canDelete) {
                IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "حذف الوحدة ${index + 1}", tint = appColors.owed) }
            }
        }
        SegmentedChoice(
            listOf(UnitType.PIECE to "حبة", UnitType.CARTON to "كرتون", UnitType.WEIGHT to "كيلو"), unit.unitType,
            onSelect = { type ->
                val label = when (type) {
                    UnitType.PIECE -> "حبة"
                    UnitType.CARTON -> "كرتون"
                    UnitType.WEIGHT -> "كيلو"
                }
                onUpdate(
                    unit.copy(
                        unitType = type, unitLabel = label, weightUnit = WeightUnit.KG,
                        itemsPerCarton = if (type == UnitType.CARTON) unit.itemsPerCarton else ""
                    )
                )
            }
        )
        OutlinedTextField(
            value = unit.unitLabel, onValueChange = { onUpdate(unit.copy(unitLabel = it)) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("اسم الوحدة") }, placeholder = { Text("حبة / علبة / كيلو") }
        )
        AnimatedVisibility(unit.unitType == UnitType.CARTON) {
            NumberField("عدد القطع في الكرتون", unit.itemsPerCarton, { onUpdate(unit.copy(itemsPerCarton = it)) }, Modifier.fillMaxWidth(), KeyboardType.Number)
        }
        AnimatedVisibility(unit.unitType == UnitType.WEIGHT) {
            Text("وحدة التخزين: كيلوغرام (كجم)", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("سعر البيع ₪", unit.price, onUpdatePrice, Modifier.weight(1f))
            NumberField("سعر الشراء ₪", unit.costPrice, onUpdateCostPrice, Modifier.weight(1f), placeholder = "اختياري")
        }
        ProfitLine(unit.price.toDoubleOrNull() ?: 0.0, unit.costPrice.toDoubleOrNull() ?: 0.0)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(if (unit.unitType == UnitType.WEIGHT) "الكمية (كجم)" else "الكمية", unit.quantityInStock, onUpdateQty, Modifier.weight(1f))
            NumberField("تنبيه عند نقص الكمية إلى", unit.lowStockThreshold, onUpdateLowStock, Modifier.weight(1f))
        }
    }
}

@Composable
private fun NumberField(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier, keyboard: KeyboardType = KeyboardType.Decimal, placeholder: String? = null
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier, singleLine = true,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }, placeholder = placeholder?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard)
    )
}

/** What one unit earns, as soon as both prices are known. */
@Composable
private fun ProfitLine(sale: Double, cost: Double) {
    if (sale <= 0 || cost <= 0) return
    val margin = sale - cost
    val word = if (margin >= 0) "ربح" else "خسارة"
    val color = if (margin >= 0) appColors.brand else appColors.owed
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(word, style = MaterialTheme.typography.titleSmall, color = color)
        Text("₪${AppNumberFormat.number(abs(margin), "%.2f")}", style = MaterialTheme.typography.titleSmall, color = color)
        Text("${AppNumberFormat.number(abs(margin / cost * 100), "%.1f")}%", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
    }
}

@Composable
private fun BarcodeField(state: AddEditProductUiState, onChange: (String) -> Unit, scan: (() -> Unit)?) {
    OutlinedTextField(
        value = state.barcode, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("الباركود (اختياري)") }, placeholder = { Text("6223001234567") },
        isError = state.barcodeConflict != null,
        supportingText = state.barcodeConflict?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    state.barcodeChecking -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = appColors.brand)
                    state.barcodeConflict != null -> Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                    state.barcode.isNotBlank() -> Icon(Icons.Rounded.CheckCircleOutline, null, tint = appColors.brand)
                }
                if (scan != null) {
                    IconButton(onClick = scan) { Icon(Icons.Rounded.QrCodeScanner, stringResource(Res.string.cd_scan_barcode), tint = appColors.brand) }
                }
            }
        }
    )
}
