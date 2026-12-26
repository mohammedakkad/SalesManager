package com.trader.salesmanager.ui.returns

import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.FactRow
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.BigAmount
import com.trader.salesmanager.ui.components.panelItems
import com.trader.salesmanager.ui.components.QuantityStepper
import com.trader.core.domain.model.ReturnUiState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Refresh
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.salesmanager.ui.theme.appColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReturnProcessScreen(
    transactionId: Long,
    onNavigateUp: () -> Unit,
    onReturnSuccess: () -> Unit,
    viewModel: ReturnViewModel
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.processingState) {
        if (state.processingState is ReturnUiState.Success) {
            onReturnSuccess()
        }
    }

    val isIdle = state.processingState == ReturnUiState.Idle
    val short = LocalShortWindow.current
    val confirm = "تأكيد الإرجاع · ₪${AppNumberFormat.number(state.totalRefund, "%.2f")}"
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("إرجاع بضاعة", subtitle = "اختر الأصناف والكميات المُرجَعة", onNavigateUp = onNavigateUp) {
                if (short && state.canConfirm) PrimaryButton(confirm, viewModel::showConfirmSheet, Modifier.padding(horizontal = 8.dp))
            }
        },
        bottomBar = {
            AnimatedVisibility(state.canConfirm && !short) {
                BottomActionBar {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("${state.selectedLines.size} أصناف", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                        PrimaryButton(confirm, viewModel::showConfirmSheet, Modifier.weight(1f))
                    }
                }
            }
        }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator(color = appColors.brand) }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)
        ) {
            (state.processingState as? ReturnUiState.Error)?.let { error ->
                item {
                    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Notice(error.message, Icons.Rounded.Warning, warning = true)
                        SecondaryButton("إعادة المحاولة", Icons.Rounded.Refresh, {
                            if (state.loadError != null) viewModel.retryLoad() else viewModel.dismissConfirmSheet()
                        })
                    }
                }
            }
            item { Text("الأصناف القابلة للإرجاع", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium) }
            panelItems(state.lines.withIndex().toList(), key = { it.value.invoiceItem.id }) { (index, line) ->
                ReturnLineRow(line, isIdle, { viewModel.toggleLine(index) }, { viewModel.updateQty(index, it) })
            }
            item {
                OutlinedTextField(
                    value = state.note, onValueChange = viewModel::updateNote, enabled = isIdle,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp), label = { Text("سبب الإرجاع (اختياري)") }
                )
            }
        }
    }

    if (state.showConfirmSheet) {
        ConfirmReturnBottomSheet(state, onConfirm = viewModel::confirmReturn, onDismiss = viewModel::dismissConfirmSheet)
    }
}

@Composable
private fun ReturnLineRow(line: ReturnLineState, interactionEnabled: Boolean, onToggle: () -> Unit, onQtyChange: (Double) -> Unit) {
    val isEnabled = interactionEnabled && line.canReturn
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().toggleable(line.isSelected, isEnabled, Role.Checkbox) { onToggle() }.heightIn(min = 64.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Checkbox(line.isSelected, onCheckedChange = null, enabled = isEnabled)
            Column(Modifier.weight(1f)) {
                Text(
                    line.productName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (line.canReturn) appColors.textPrimary else appColors.textSubtle
                )
                Text(
                    "₪${AppNumberFormat.number(line.invoiceItem.pricePerUnit, "%.2f")} / ${line.unitLabel}",
                    style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
                )
            }
            when {
                !line.canReturn -> Tag("تم إرجاع كامل الكمية مسبقاً", appColors.textSecondary, appColors.surfaceVariant)
                line.maxReturnable < line.invoiceItem.quantity ->
                    Tag("متبقي ${line.maxReturnable.toInt()}", appColors.warning, appColors.warningSoft)
            }
            if (line.isSelected) Text("₪${AppNumberFormat.number(line.refundAmount, "%.2f")}", style = MaterialTheme.typography.titleMedium)
        }
        AnimatedVisibility(line.isSelected && line.maxReturnable > 0.0) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text("الكمية المُرجَعة", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                    if (line.lostProfit > 0) {
                        Text(
                            "خسارة ₪${AppNumberFormat.number(line.lostProfit, "%.2f")}", style = MaterialTheme.typography.bodySmall,
                            color = appColors.textSecondary
                        )
                    }
                }
                QuantityStepper(
                    "${line.returnQty.toInt()} / ${line.maxReturnable.toInt()}", "تقليل كمية ${line.productName}", "زيادة كمية ${line.productName}",
                    { onQtyChange(line.returnQty - 1) }, { onQtyChange(line.returnQty + 1) },
                    canLess = isEnabled && line.returnQty > 0.0, canMore = isEnabled && line.returnQty < line.maxReturnable
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmReturnBottomSheet(state: ReturnScreenState, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val isSending = state.processingState is ReturnUiState.Loading
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = appColors.cardBackground) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("تأكيد الإرجاع", style = MaterialTheme.typography.headlineMedium)
            state.selectedLines.forEach { line ->
                FactRow(
                    "${line.productName} × ${line.returnQty.toInt()} ${line.unitLabel}", "₪${AppNumberFormat.number(line.refundAmount, "%.2f")}"
                )
            }
            RowDivider()
            Text("إجمالي الاسترداد", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
            BigAmount(state.totalRefund)
            if (state.totalLostProfit > 0) {
                Notice(
                    "سيتم تسجيل خسارة ₪${AppNumberFormat.number(state.totalLostProfit, "%.2f")} من هامش الربح", Icons.Rounded.Warning, warning = true
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f), enabled = !isSending) { Text("إلغاء") }
                PrimaryButton("تأكيد الإرجاع", onConfirm, Modifier.weight(2f), busy = isSending)
            }
        }
    }
}
