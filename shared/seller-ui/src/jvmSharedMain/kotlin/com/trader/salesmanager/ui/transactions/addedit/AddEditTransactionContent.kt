package com.trader.salesmanager.ui.transactions.addedit

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import com.trader.salesmanager.ui.inventory.invoice.InvoiceLineItem
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.SegmentedChoice
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.Add
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.submitOnEnter
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.trader.core.domain.model.PaymentType
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.salesmanager.ui.theme.appColors

/** The form for a new sale or an existing one, with or without products from the stock. */
@Composable
fun AddEditTransactionContent(
    transactionId: Long?,
    preselectedCustomerId: Long?,
    onNavigateUp: () -> Unit,
    onNavigateToInvoiceItems: (customerName: String, existingLinesJson: String?) -> Unit,
    viewModel: AddEditTransactionViewModel,
    paymentMethods: PaymentMethodRepository
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadPaymentMethods(paymentMethods)
        viewModel.loadTransaction(transactionId)
        viewModel.preselect(preselectedCustomerId)
    }
    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) onNavigateUp()
    }

    val items = @Composable {
        ItemsPanel(uiState.pendingLines) { onNavigateToInvoiceItems(uiState.selectedCustomer?.name ?: "زبون", viewModel.serializePendingLines()) }
    }
    val customer = @Composable {
        PickField(
            "الزبون *", uiState.selectedCustomer?.name ?: "", uiState.customers, { it.name }, viewModel::selectCustomer,
            isError = uiState.error == "اختر الزبون"
        )
    }
    val payment = @Composable {
        Labelled("نوع الدفع") {
            SegmentedChoice(listOf(PaymentType.DEBT to "دين", PaymentType.CASH to "كاش"), uiState.paymentType, viewModel::updatePaymentType)
        }
        Labelled("حالة الدفع") {
            SegmentedChoice(listOf(true to "مدفوع", false to "غير مدفوع"), uiState.isPaid, viewModel::updateIsPaid)
        }
        PickField("طريقة الدفع", uiState.selectedPaymentMethod?.name ?: "", uiState.paymentMethods, { it.name }, viewModel::selectPaymentMethod)
        OutlinedTextField(
            value = uiState.note, onValueChange = viewModel::updateNote, label = { Text("ملاحظة (اختياري)") },
            modifier = Modifier.fillMaxWidth(), maxLines = 3, shape = MaterialTheme.shapes.small
        )
    }
    val total = @Composable {
        OutlinedTextField(
            value = uiState.amount,
            onValueChange = { v -> viewModel.updateAmount(v.filter { it.isDigit() || it == '.' || it in '٠'..'٩' || it in '۰'..'۹' }) },
            label = { Text("المبلغ الإجمالي ₪ *") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.small,
            textStyle = MaterialTheme.typography.displayMedium,
            isError = uiState.error == "أدخل مبلغ صحيح"
        )
        uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        PrimaryButton(
            text = when {
                uiState.isLoading -> "جارٍ الحفظ..."
                uiState.isSaved -> "تم الحفظ بنجاح"
                uiState.isRestoringLines -> "جارٍ تجهيز الأصناف"
                else -> "حفظ العملية"
            },
            // 🔴 تعطيل الزر إذا كان التطبيق يحفظ الآن أو إذا تم الحفظ بنجاح
            onClick = viewModel::save, enabled = !uiState.isLoading && !uiState.isSaved && !uiState.isRestoringLines,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        )
    }
    val header = @Composable { ScreenHeader(if (uiState.isEditMode) "تعديل العملية" else "إضافة عملية", onNavigateUp = onNavigateUp) }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(appColors.screenBackground).imePadding()
            .submitOnEnter(LocalComputerInput.current, !uiState.isLoading && !uiState.isSaved && !uiState.isRestoringLines, viewModel::save)
    ) {
        if (maxWidth >= 720.dp) {
            // Products on one side, the money on the other: the total and its button are always in the same place.
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f)) {
                    header()
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) { items() }
                }
                Surface(Modifier.width(360.dp).fillMaxHeight(), color = appColors.cardBackground) {
                    Column(Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical)).padding(20.dp)) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            customer()
                            payment()
                        }
                        RowDivider(Modifier.padding(vertical = 12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { total() }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                header()
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    customer()
                    items()
                    payment()
                }
                BottomActionBar { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { total() } }
            }
        }
    }
}

@Composable
private fun Labelled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        content()
    }
}

/** The products taken from the stock; without any, the total alone is a complete sale. */
@Composable
private fun ItemsPanel(lines: List<InvoiceLineItem>, onEdit: () -> Unit) {
    if (lines.isEmpty()) {
        SecondaryButton("إضافة أصناف من المخزن (اختياري)", Icons.Rounded.Add, onEdit, Modifier.fillMaxWidth())
        return
    }
    Panel(title = "أصناف الفاتورة ✓ (${lines.size} صنف)", trailing = { TextButton(onClick = onEdit) { Text("تعديل") } }) {
        lines.forEachIndexed { index, line ->
            if (index > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("${line.product.product.name} × ${line.displayQtyLabel}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("₪${AppNumberFormat.number(line.totalPrice, "%.2f")}", Modifier.widthIn(min = 84.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> PickField(label: String, value: String, options: List<T>, name: (T) -> String, onPick: (T) -> Unit, isError: Boolean = false) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, label = { Text(label) }, isError = isError, shape = MaterialTheme.shapes.small,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(name(option)) }, onClick = { onPick(option); expanded = false }) }
        }
    }
}
