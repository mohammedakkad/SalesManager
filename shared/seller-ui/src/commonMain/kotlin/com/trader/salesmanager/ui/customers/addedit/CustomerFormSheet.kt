package com.trader.salesmanager.ui.customers.addedit

import com.trader.salesmanager.ui.components.FormSheet
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.submitOnEnter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.salesmanager.ui.theme.appColors

/** Adds a customer, or changes [customerId], over the page it was opened from. */
@Composable
fun CustomerFormSheet(customerId: Long?, onClose: () -> Unit, viewModel: AddEditCustomerViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(customerId) { viewModel.loadCustomer(customerId) }

    val canSubmit = uiState.canSave && !uiState.isLoading
    FormSheet(
        if (customerId != null) "تعديل بيانات الزبون" else "إضافة زبون جديد", onClose,
        keep = uiState.name.isNotEmpty() || uiState.phone.isNotEmpty(), busy = uiState.isLoading,
        modifier = Modifier.submitOnEnter(LocalComputerInput.current, canSubmit, viewModel::save)
    ) { close ->
        val name = remember { FocusRequester() }
        LaunchedEffect(uiState.isSaved) { if (uiState.isSaved) close() }
        LaunchedEffect(Unit) { if (customerId == null) name.requestFocus() } // the only thing to do here is to type
        NameField(uiState, viewModel::updateName, Modifier.focusRequester(name))
        AnimatedVisibility(uiState.isReservedName) {
            Notice(
                "\"الزبون الزائر\" هو حساب افتراضي لتسجيل عمليات سريعة بدون تحديد زبون. الرجاء استخدام اسم مختلف لزبونك الجديد.",
                Icons.Rounded.Info, warning = true, title = "اسم محجوز للنظام"
            )
        }
        Spacer(Modifier.height(8.dp))
        PhoneField(uiState, viewModel::updatePhone) { if (canSubmit) viewModel.save() }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            if (uiState.isEditMode) "حفظ التعديلات" else "إضافة الزبون", viewModel::save, Modifier.fillMaxWidth(),
            enabled = uiState.canSave, busy = uiState.isLoading
        )
    }
}

@Composable
private fun NameField(uiState: AddEditCustomerUiState, onChange: (String) -> Unit, modifier: Modifier) {
    // A reserved name is explained by the notice below the field.
    val message = if (uiState.nameError == "reserved") null else uiState.nameError ?: uiState.error
    OutlinedTextField(
        value = uiState.name, onValueChange = onChange, modifier = modifier.fillMaxWidth(), singleLine = true,
        label = { Text("اسم الزبون *") }, placeholder = { Text("مثال: أحمد محمد") },
        // On a computer Enter saves (submitOnEnter) and Tab moves on; a phone's keyboard has one key for the next field.
        keyboardOptions = KeyboardOptions(imeAction = if (LocalComputerInput.current == null) ImeAction.Next else ImeAction.Default),
        isError = uiState.nameError != null && uiState.nameError != "reserved",
        supportingText = message?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
        trailingIcon = when {
            uiState.isReservedName -> { { Icon(Icons.Rounded.Block, null, tint = MaterialTheme.colorScheme.error) } }
            uiState.name.trim().length >= 2 -> { { Icon(Icons.Rounded.CheckCircleOutline, null, tint = appColors.brand) } }
            else -> null
        }
    )
}

@Composable
private fun PhoneField(uiState: AddEditCustomerUiState, onChange: (String) -> Unit, onDone: () -> Unit) {
    OutlinedTextField(
        value = uiState.phone, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("رقم الهاتف") }, placeholder = { Text("05XXXXXXXX") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        isError = uiState.phoneError != null,
        trailingIcon = {
            when {
                uiState.phoneChecking -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = appColors.brand)
                uiState.phoneError != null -> Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                uiState.phone.length == 10 -> Icon(Icons.Rounded.CheckCircleOutline, null, tint = appColors.brand)
            }
        },
        supportingText = {
            val error = uiState.phoneError
            when {
                error != null -> Text(error, color = MaterialTheme.colorScheme.error)
                uiState.phone.isEmpty() -> Text("اختياري")
                else -> Text("${uiState.phone.length}/10")
            }
        }
    )
}
