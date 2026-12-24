package com.trader.salesmanager.ui.boxes

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.BigAmount
import androidx.compose.material3.TextButton
import com.trader.salesmanager.sharedui.resources.*
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Payment
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.submitOnEnter
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.AdjustmentReason
import com.trader.core.domain.model.CashBox
import com.trader.core.domain.model.CashBoxMovement
import com.trader.core.domain.model.CashBoxMovementType
import com.trader.core.domain.model.PaymentType
import com.trader.salesmanager.ui.components.AnimatedCounter
import com.trader.salesmanager.ui.components.EmptyState
import java.util.Date
import com.trader.salesmanager.ui.theme.appColors

/** The balance of every payment method, with its movements. [onError] tells the user why a change failed. */
@Composable
fun BoxesContent(
    onNavigateUp: () -> Unit,
    viewModel: BoxesViewModel,
    onError: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val errorText = when (val error = uiState.error) {
        null -> null
        BoxesError.InvalidAmount -> stringResource(Res.string.boxes_error_invalid_amount)
        is BoxesError.Failed -> stringResource(Res.string.boxes_error_generic, error.message)
    }
    LaunchedEffect(uiState.error) {
        errorText?.let { msg ->
            onError(msg)
            viewModel.clearError()
        }
    }

    var initDialogBox by remember { mutableStateOf<CashBox?>(null) }
    var adjustDialogBox by remember { mutableStateOf<CashBox?>(null) }

    initDialogBox?.let { box ->
        InitialBalanceDialog(
            box = box,
            isSaving = uiState.isSaving,
            onConfirm = { amount ->
                viewModel.setInitialBalance(box.id, amount) { initDialogBox = null }
            },
            onDismiss = { initDialogBox = null }
        )
    }

    adjustDialogBox?.let { box ->
        AdjustBalanceDialog(
            box = box,
            isSaving = uiState.isSaving,
            onConfirm = { amount, note, reason ->
                viewModel.adjustBalance(box.id, amount, note, reason) { adjustDialogBox = null }
            },
            onDismiss = { adjustDialogBox = null }
        )
    }

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(stringResource(Res.string.boxes_title), subtitle = stringResource(Res.string.boxes_subtitle), onNavigateUp = onNavigateUp)
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column {
                Text(stringResource(Res.string.boxes_total_balance), style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                BigAmount(uiState.totalBalance)
                Text(
                    stringResource(
                        Res.string.boxes_initialized_count, AppNumberFormat.number(uiState.initializedCount, "%d"),
                        AppNumberFormat.number(uiState.boxes.size, "%d")
                    ),
                    style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary
                )
            }
            if (!uiState.isLoading && uiState.boxes.isEmpty()) {
                EmptyState(Icons.Rounded.Inbox, stringResource(Res.string.boxes_empty_title), stringResource(Res.string.boxes_empty_subtitle))
            } else {
                Panel(title = stringResource(Res.string.boxes_section_title)) {
                    uiState.boxes.forEachIndexed { index, box ->
                        if (index > 0) RowDivider()
                        BoxRow(
                            box = box, type = uiState.paymentTypes[box.paymentMethodId] ?: PaymentType.OTHER,
                            isExpanded = uiState.expandedBoxId == box.id, boxMovements = uiState.movementsForBox(box.id),
                            onToggleExpand = { viewModel.toggleBoxExpanded(box.id) },
                            onSetInitialBalance = { initDialogBox = box }, onAdjustBalance = { adjustDialogBox = box }
                        )
                    }
                }
                Panel(title = stringResource(Res.string.boxes_movements_title)) {
                    if (uiState.movements.isEmpty()) {
                        EmptyState(
                            Icons.Rounded.Receipt, stringResource(Res.string.boxes_movements_empty_title),
                            stringResource(Res.string.boxes_movements_empty_subtitle)
                        )
                    }
                    uiState.movements.forEachIndexed { index, movement ->
                        if (index > 0) RowDivider()
                        MovementRow(movement, showBox = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxRow(
    box: CashBox,
    type: PaymentType,
    isExpanded: Boolean,
    boxMovements: List<CashBoxMovement>,
    onToggleExpand: () -> Unit,
    onSetInitialBalance: () -> Unit,
    onAdjustBalance: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggleExpand).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(boxIcon(box.paymentMethodName, type), null, Modifier.size(22.dp), tint = appColors.textSecondary)
        Column(Modifier.weight(1f)) {
            Text(box.paymentMethodName.ifEmpty { "—" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (box.isInitialized) stringResource(Res.string.boxes_last_update, formatRelativeTime(box.updatedAt))
                else stringResource(Res.string.boxes_awaiting_initial),
                style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
            )
        }
        if (box.isInitialized) {
            AnimatedCounter(
                box.currentBalance, style = MaterialTheme.typography.titleLarge,
                color = if (box.currentBalance < 0) appColors.owed else appColors.textPrimary
            )
            IconButton(onClick = onAdjustBalance) {
                Icon(Icons.Rounded.Tune, stringResource(Res.string.boxes_adjust_balance), tint = appColors.brand)
            }
            Icon(if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = appColors.textSubtle)
        } else {
            TextButton(onClick = onSetInitialBalance) { Text(stringResource(Res.string.boxes_set_initial)) }
        }
    }
    AnimatedVisibility(isExpanded && box.isInitialized) {
        Column(
            Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(MaterialTheme.shapes.small).background(appColors.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(stringResource(Res.string.boxes_box_movements_title), style = MaterialTheme.typography.labelLarge, color = appColors.textSecondary)
            if (boxMovements.isEmpty()) {
                Text(
                    stringResource(Res.string.boxes_movements_empty_subtitle), Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
                )
            }
            boxMovements.forEachIndexed { index, movement ->
                if (index > 0) RowDivider()
                MovementRow(movement, showBox = false)
            }
        }
    }
}

@Composable
private fun MovementRow(movement: CashBoxMovement, showBox: Boolean) {
    val kind = movementTypeLabel(movement.type)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (showBox) movement.paymentMethodName else kind, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (showBox) Text(kind, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
            if (movement.note.isNotBlank()) {
                Text(
                    movement.note, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(formatRelativeTime(movement.createdAt), style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        Text(
            formatSignedAmount(movement.amountDelta), Modifier.widthIn(min = 80.dp), style = MaterialTheme.typography.titleMedium,
            color = if (movement.amountDelta >= 0) appColors.brand else appColors.owed
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdjustBalanceDialog(
    box: CashBox,
    isSaving: Boolean,
    onConfirm: (String, String?, AdjustmentReason) -> Unit,
    onDismiss: () -> Unit
) {
    var amountInput by remember { mutableStateOf(box.currentBalance.toString()) }
    var noteInput by remember { mutableStateOf("") }
    var selectedReason by remember { mutableStateOf(AdjustmentReason.CORRECTION) }
    val reasons = AdjustmentReason.entries

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        icon = { Icon(Icons.Rounded.Edit, null, tint = appColors.brand) },
        title = { Text(stringResource(Res.string.boxes_adjust_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(Res.string.boxes_adjust_dialog_body, box.paymentMethodName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    enabled = !isSaving,
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text(stringResource(Res.string.boxes_amount_label)) },
                    placeholder = { Text(stringResource(Res.string.boxes_amount_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    enabled = !isSaving,
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text(stringResource(Res.string.boxes_note_label)) },
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(Res.string.boxes_reason_label),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    reasons.forEach { reason ->
                        FilterChip(
                            enabled = !isSaving,
                            selected = selectedReason == reason,
                            onClick = { selectedReason = reason },
                            label = { Text(stringResource(reason.label)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = appColors.brand.copy(0.15f),
                                selectedLabelColor = appColors.brand
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        amountInput.trim(),
                        noteInput.trim().ifBlank { null },
                        selectedReason
                    )
                },
                enabled = !isSaving && amountInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) { Text(stringResource(Res.string.boxes_save)) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSaving) {
                Text(stringResource(Res.string.boxes_cancel))
            }
        },
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun InitialBalanceDialog(
    box: CashBox,
    isSaving: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        icon = { Icon(Icons.Rounded.Savings, null, tint = appColors.brand) },
        title = { Text(stringResource(Res.string.boxes_initial_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(Res.string.boxes_initial_dialog_body, box.paymentMethodName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    enabled = !isSaving,
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(stringResource(Res.string.boxes_amount_label)) },
                    placeholder = { Text(stringResource(Res.string.boxes_amount_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                        .submitOnEnter(LocalComputerInput.current, !isSaving && input.isNotBlank()) { onConfirm(input.trim()) }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(input.trim()) },
                enabled = !isSaving && input.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) { Text(stringResource(Res.string.boxes_save)) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSaving) {
                Text(stringResource(Res.string.boxes_cancel))
            }
        },
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun movementTypeLabel(type: CashBoxMovementType): String = when (type) {
    CashBoxMovementType.INITIAL_BALANCE -> stringResource(Res.string.boxes_movement_initial)
    CashBoxMovementType.TRANSACTION_EFFECT -> stringResource(Res.string.boxes_movement_transaction)
    CashBoxMovementType.MANUAL_ADJUSTMENT -> stringResource(Res.string.boxes_movement_adjustment)
}

private fun boxIcon(name: String, type: PaymentType): ImageVector {
    val effectiveType = if (type == PaymentType.OTHER) {
        when {
            name.contains("بنك") -> PaymentType.BANK
            name.contains("كاش") -> PaymentType.CASH
            name.contains("محفظة") || name.contains("pay", ignoreCase = true) -> PaymentType.WALLET
            else -> PaymentType.OTHER
        }
    } else type

    return when (effectiveType) {
        PaymentType.BANK -> Icons.Rounded.AccountBalance
        PaymentType.CASH -> Icons.Rounded.Payments
        PaymentType.WALLET -> Icons.Rounded.AccountBalanceWallet
        PaymentType.DEBT -> Icons.Rounded.Payment
        PaymentType.OTHER -> Icons.Rounded.Payment
    }
}

@Composable
private fun formatRelativeTime(millis: Long): String {
    val diff = System.currentTimeMillis() - millis
    return when {
        diff < 60_000L -> stringResource(Res.string.boxes_time_now)
        diff < 3_600_000L -> stringResource(Res.string.boxes_time_minutes, AppNumberFormat.number(diff / 60_000, "%d"))
        diff < 86_400_000L -> stringResource(Res.string.boxes_time_hours, AppNumberFormat.number(diff / 3_600_000, "%d"))
        else -> AppNumberFormat.formatDate("dd/MM", Date(millis))
    }
}

private fun formatSignedAmount(delta: Double): String {
    val prefix = if (delta >= 0) "+" else ""
    return prefix + AppNumberFormat.number(delta, "%.2f")
}
