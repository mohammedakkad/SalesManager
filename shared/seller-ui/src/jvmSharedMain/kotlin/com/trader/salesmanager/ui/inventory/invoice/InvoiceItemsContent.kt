package com.trader.salesmanager.ui.inventory.invoice

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import com.trader.salesmanager.ui.components.TwoPanes
import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.ModernSearchBar
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.panelItems
import com.trader.salesmanager.ui.components.QuantityStepper
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.model.UnitType
import com.trader.salesmanager.ui.input.OnUsbScan
import com.trader.salesmanager.ui.scanner.BarcodeScanner
import com.trader.salesmanager.ui.theme.appColors

/** Collects the products of a sale with their quantities and prices, and returns them once confirmed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceItemsContent(
    customerName: String,
    onNavigateUp: () -> Unit,
    existingLinesJson: String?,
    onConfirm: (lines: List<InvoiceLineItem>, totalAmount: Double) -> Unit,
    viewModel: InvoiceItemsViewModel,
    barcodeScanner: BarcodeScanner?
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showScanner by rememberSaveable {
        mutableStateOf(false)
    }
    var showSearch by rememberSaveable {
        mutableStateOf(false)
    }
    var editingIndex by rememberSaveable {
        mutableStateOf<Int?>(null)
    }
    var barcodeNotFound by remember {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(existingLinesJson) {
        if (!existingLinesJson.isNullOrEmpty()) {
            viewModel.loadExistingLines(existingLinesJson)
        }
    }

    barcodeNotFound?.let {
        barcode ->
        AlertDialog(
            onDismissRequest = {
                barcodeNotFound = null
            },
            icon = {
                Icon(Icons.Rounded.QrCodeScanner, null, tint = appColors.owed)
            },
            title = {
                Text("باركود غير موجود", fontWeight = FontWeight.Bold)
            },
            text = {
                Text("\"$barcode\" غير موجود في المخزن.")
            },
            confirmButton = {
                Button(onClick = {
                    barcodeNotFound = null
                }) {
                    Text("حسناً")
                }
            },
            shape = RoundedCornerShape(12.dp)
        )
    }

    // ✅ الإصلاح الأول: نحصل على line مباشرة من state.lines[index]
    // هكذا أي تغيير في ViewModel (وحدة الوزن مثلاً) ينعكس فوراً على الـ Dialog
    editingIndex?.let {
        index ->
        val line = state.lines.getOrNull(index)
        if (line != null) {
            EditLineDialog(
                line = line,
                onUpdateQty = {
                    viewModel.updateDisplayQty(index, it)
                },
                onUpdatePrice = {
                    viewModel.updatePrice(index, it)
                },
                onUpdateUnit = {
                    viewModel.updateUnit(index, it)
                },
                onUpdateWeightUnit = {
                    viewModel.updateWeightUnit(index, it)
                },
                onRemove = {
                    viewModel.removeLine(index); editingIndex = null
                },
                onDismiss = {
                    editingIndex = null
                }
            )
        } else {
            // الصنف حُذف — أغلق الـ Dialog
            editingIndex = null
        }
    }

    val addScanned: (String) -> Unit = { barcode ->
        viewModel.onBarcodeScanned(barcode, onNotFound = { barcodeNotFound = it })
    }
    OnUsbScan(addScanned)
    if (showScanner && barcodeScanner != null) {
        barcodeScanner(
            {
                barcode ->
                showScanner = false
                addScanned(barcode)
            },
            {
                showScanner = false
            }
        )
        return
    }

    val short = LocalShortWindow.current
    // Read where they are shown, so that typing in the search does not draw the page again.
    val confirm = { onConfirm(state.lines, state.totalAmount) }
    val confirmText = {
        when {
            state.lines.isEmpty() -> "أضف أصناف أولاً"
            state.hasOverStockWarnings -> "تأكيد رغم تجاوز المخزون  ₪${state.totalAmount.formatAmount()}"
            else -> "تأكيد  ₪${state.totalAmount.formatAmount()}"
        }
    }
    val lines = @Composable { modifier: Modifier ->
        if (state.lines.isEmpty()) {
            Box(modifier.fillMaxWidth(), Alignment.Center) {
                EmptyState(Icons.Rounded.ShoppingCart, "لا توجد أصناف بعد", "امسح باركود أو ابحث عن صنف")
            }
        } else {
            LazyColumn(modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                panelItems(state.lines.withIndex().toList(), key = { it.value.tempId }) { (index, line) ->
                    InvoiceLineRow(
                        line = line,
                        onEdit = { editingIndex = index },
                        onIncrement = { viewModel.updateDisplayQty(index, line.displayQty + 1) },
                        onDecrement = { viewModel.updateDisplayQty(index, line.displayQty - 1) }
                    )
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Where there is room, the products of the stock are always open beside the invoice.
    val beside = maxWidth >= TwoPanes
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("أصناف الفاتورة", subtitle = "الزبون: $customerName", onNavigateUp = onNavigateUp) {
                if (barcodeScanner != null) {
                    IconButton(onClick = { showScanner = true }) { Icon(Icons.Rounded.QrCodeScanner, "مسح الباركود", tint = appColors.brand) }
                }
                if (!beside) IconButton(onClick = { showSearch = !showSearch }) {
                    Icon(Icons.Rounded.Search, "البحث عن صنف", tint = if (showSearch) appColors.brand else appColors.textPrimary)
                }
                if (short) PrimaryButton(confirmText(), confirm, Modifier.padding(horizontal = 8.dp), enabled = state.lines.isNotEmpty())
            }
        },
        bottomBar = { if (!short) ConfirmBar(state.lines.size, confirmText(), state.hasOverStockWarnings, confirm) }
    ) { padding ->
        if (beside) {
            Row(Modifier.fillMaxSize().padding(padding)) {
                ProductPicker(state.searchQuery, viewModel::setQuery, state.offered, viewModel::addProductWithUnit, Modifier.weight(1f))
                lines(Modifier.weight(1.15f).fillMaxHeight())
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            AnimatedVisibility(showSearch) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    ModernSearchBar(state.searchQuery, viewModel::setQuery, placeholder = "ابحث عن صنف...")
                    if (state.searchResults.isNotEmpty()) {
                        Panel(Modifier.padding(top = 8.dp).heightIn(max = 320.dp)) {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                state.searchResults.forEachIndexed { index, product ->
                                    if (index > 0) RowDivider()
                                    SearchResult(product) { unit ->
                                        viewModel.addProductWithUnit(product, unit)
                                        showSearch = false
                                    }
                                }
                            }
                        }
                    }
                }
            }
            lines(Modifier.weight(1f))
        }
    }
    }
}

/** The products of the stock; a touch adds one to the invoice, and the search is ready for the next. */
@Composable
private fun ProductPicker(
    query: String, onQuery: (String) -> Unit, products: List<ProductWithUnits>, onAdd: (ProductWithUnits, ProductUnit) -> Unit, modifier: Modifier
) {
    Column(modifier.fillMaxHeight().padding(start = 16.dp)) {
        ModernSearchBar(query, onQuery, Modifier.padding(bottom = 10.dp), "ابحث عن صنف...")
        if (products.isEmpty() && query.isNotEmpty()) EmptyState(Icons.Rounded.Search, "لا توجد نتائج", "جرّب اسمًا أو باركودًا آخر")
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            panelItems(products, key = { it.product.id }) { product -> Column { SearchResult(product) { onAdd(product, it) } } }
        }
    }
}

/** The warning stays beside the button that it is about. */
@Composable
private fun ConfirmBar(count: Int, text: String, overStock: Boolean, onConfirm: () -> Unit) {
    BottomActionBar {
        AnimatedVisibility(overStock) {
            Notice("بعض الأصناف تتجاوز الكمية المتاحة في المخزون", Icons.Rounded.Warning, Modifier.padding(bottom = 10.dp), warning = true)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (count > 0) {
                Text("$count صنف", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
            }
            PrimaryButton(text, onConfirm, Modifier.weight(1f), enabled = count > 0)
        }
    }
}

@Composable
private fun InvoiceLineRow(line: InvoiceLineItem, onEdit: () -> Unit, onIncrement: () -> Unit, onDecrement: () -> Unit) {
    val name = "${line.product.product.name} (${line.selectedUnit.unitLabel})"
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(line.product.product.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "₪${line.effectivePrice.formatAmount()} / ${line.selectedUnit.unitLabel}",
                    style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
                )
            }
            if (line.customPrice != null) Tag("معدّل", appColors.warning, appColors.warningSoft)
            Text("₪${line.totalPrice.formatAmount()}", style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, "تعديل $name", Modifier.size(20.dp), tint = appColors.brand) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                if (line.kgLabel.isNotEmpty()) Text(line.kgLabel, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                if (line.isOverStock) {
                    Text(
                        "نقص ${line.overStockAmount.formatQty()} ${line.selectedUnit.unitLabel}",
                        style = MaterialTheme.typography.labelLarge, color = appColors.warning
                    )
                    Text(
                        "${line.quantity.formatQty()} من ${line.stockAvailable.formatQty()} متاح",
                        style = MaterialTheme.typography.bodySmall, color = appColors.warning
                    )
                } else if (line.stockAvailable != Double.MAX_VALUE) {
                    Text("متاح: ${line.stockAvailable.formatQty()}", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                }
            }
            QuantityStepper(line.displayQtyLabel, "تقليل كمية $name", "زيادة كمية $name", onDecrement, onIncrement)
        }
    }
}

/** A product with one unit is added with one press; otherwise each unit has its own line. */
@Composable
private fun SearchResult(product: ProductWithUnits, onSelect: (ProductUnit) -> Unit) {
    product.units.forEach { unit ->
        Row(
            Modifier.fillMaxWidth().clickable { onSelect(unit) }.heightIn(min = 48.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(product.product.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (product.units.size > 1) Text(unit.unitLabel, style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
            Text("₪${unit.price.formatAmount()}", style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun EditLineDialog(
    line: InvoiceLineItem,
    onUpdateQty: (Double) -> Unit,
    onUpdatePrice: (Double?) -> Unit,
    onUpdateUnit: (ProductUnit) -> Unit,
    onUpdateWeightUnit: (SaleWeightUnit) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var qtyInput by remember(line.tempId) {
        mutableStateOf(line.displayQty.formatQty())
    }
    var priceInput by remember(line.tempId) {
        mutableStateOf(line.customPrice?.formatAmount() ?: "")
    }

    // ── حالة محلية لوحدة الوزن لتحديث UI فوري عند الضغط ────────
    var selectedWeightUnit by remember(line.tempId) {
        mutableStateOf(line.displayWeightUnit)
    }

    // مزامنة مع ViewModel في حال تغيير خارجي
    LaunchedEffect(line.displayWeightUnit) {
        if (selectedWeightUnit != line.displayWeightUnit) {
            selectedWeightUnit = line.displayWeightUnit
        }
        // تحديث حقل الكمية ليعكس الوحدة الجديدة
        val currentKg = line.quantity
        val newDisplay = fromKgQuantity(currentKg, line.displayWeightUnit)
        qtyInput = newDisplay.formatQty()
    }

    val isWeightProduct = line.selectedUnit.unitType == UnitType.WEIGHT

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(12.dp),
        title = {
            Text(line.product.product.name,
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary)
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {

                // ── اختيار وحدة المنتج (كيلو / كرتون / حبة) ──────
                if (line.product.units.size > 1) {
                    Text("الوحدة:",
                        style = MaterialTheme.typography.labelLarge,
                        color = appColors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.product.units.forEach {
                            unit ->
                            FilterChip(
                                selected = line.selectedUnit.id == unit.id,
                                onClick = {
                                    onUpdateUnit(unit)
                                },
                                label = {
                                    Text(unit.unitLabel)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.brand.copy(0.15f),
                                    selectedLabelColor = appColors.brand
                                )
                            )
                        }
                    }
                }

                // ── اختيار وحدة الوزن التجارية ────────────────────
                if (isWeightProduct) {
                    Text("وحدة الكمية:",
                        style = MaterialTheme.typography.labelLarge,
                        color = appColors.textSecondary)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        SaleWeightUnit.entries.forEach {
                            wu ->
                            val isSelected = selectedWeightUnit == wu
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    // ① تحديث فوري للـ UI
                                    selectedWeightUnit = wu
                                    // ② تحديث حقل الكمية فوراً بالوحدة الجديدة
                                    val currentKg = line.quantity
                                    qtyInput = fromKgQuantity(currentKg, wu).formatQty()
                                    // ③ تحديث ViewModel
                                    onUpdateWeightUnit(wu)
                                },
                                label = {
                                    Text(wu.labelAr)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.brand.copy(0.15f),
                                    selectedLabelColor = appColors.brand,
                                    containerColor = appColors.cardBackground,
                                    labelColor = appColors.textSecondary
                                )
                            )
                        }
                    }
                    // تلميح: الكيلو المكافئ
                    val enteredQty = qtyInput.toSafeDouble()
                    if (enteredQty != null && enteredQty > 0 && selectedWeightUnit != SaleWeightUnit.KG) {
                        val kgEquiv = toKgQuantity(enteredQty, selectedWeightUnit)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.brand.copy(0.1f)
                        ) {
                            Text(
                                "= ${kgEquiv.formatQty()} كيلو",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = appColors.brand,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // ── إدخال الكمية ──────────────────────────────────
                OutlinedTextField(
                    value = qtyInput,
                    onValueChange = {
                        qtyInput = it.toLatinDigits()
                    },
                    label = {
                        Text(
                            if (isWeightProduct) "الكمية (${selectedWeightUnit.labelAr})"
                            else "الكمية"
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // ── سعر مخصص ─────────────────────────────────────
                OutlinedTextField(
                    value = priceInput,
                    onValueChange = {
                        priceInput = it.toLatinDigits()
                    },
                    label = {
                        Text("سعر مخصص (فارغ = افتراضي ₪${line.selectedUnit.price.formatAmount()})")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    qtyInput.toSafeDouble()?.let {
                        onUpdateQty(it)
                    }
                    onUpdatePrice(priceInput.toSafeDouble())
                    onDismiss()
                },
                enabled = (qtyInput.toSafeDouble() ?: 0.0) > 0,
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) {
                Text("تطبيق")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    onRemove(); onDismiss()
                }) {
                    Text("حذف", color = appColors.owed)
                }
                OutlinedButton(onClick = onDismiss) {
                    Text("إلغاء")
                }
            }
        }
    )
}
