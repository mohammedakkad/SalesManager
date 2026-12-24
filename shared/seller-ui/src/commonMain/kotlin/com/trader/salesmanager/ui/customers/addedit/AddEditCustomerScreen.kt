package com.trader.salesmanager.ui.customers.addedit

import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.Notice
import androidx.compose.material3.Scaffold
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.submitOnEnter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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

@Composable
fun AddEditCustomerScreen(
    customerId: Long?,
    onNavigateUp: () -> Unit,
    viewModel: AddEditCustomerViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(customerId) {
        viewModel.loadCustomer(customerId)
    }
    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) onNavigateUp()
    }

    Scaffold(
        modifier = Modifier.submitOnEnter(LocalComputerInput.current, uiState.canSave && !uiState.isLoading, viewModel::save),
        containerColor = appColors.screenBackground,
        topBar = { ScreenHeader(if (uiState.isEditMode) "تعديل بيانات الزبون" else "إضافة زبون جديد", onNavigateUp = onNavigateUp) },
        bottomBar = {
            BottomActionBar {
                PrimaryButton(
                    if (uiState.isEditMode) "حفظ التعديلات" else "إضافة الزبون", viewModel::save, Modifier.fillMaxWidth(),
                    enabled = uiState.canSave, busy = uiState.isLoading
                )
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)
        ) {
            Panel {
                Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NameField(uiState, viewModel::updateName)
                    AnimatedVisibility(uiState.isReservedName) {
                        Notice(
                            "\"الزبون الزائر\" هو حساب افتراضي لتسجيل عمليات سريعة بدون تحديد زبون. الرجاء استخدام اسم مختلف لزبونك الجديد.",
                            Icons.Rounded.Info, warning = true, title = "اسم محجوز للنظام"
                        )
                    }
                    PhoneField(uiState, viewModel::updatePhone)
                }
            }
        }
    }
}

@Composable
private fun NameField(uiState: AddEditCustomerUiState, onChange: (String) -> Unit) {
    // A reserved name is explained by the notice below the field.
    val message = if (uiState.nameError == "reserved") null else uiState.nameError ?: uiState.error
    OutlinedTextField(
        value = uiState.name, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("اسم الزبون *") }, placeholder = { Text("مثال: أحمد محمد") },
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
private fun PhoneField(uiState: AddEditCustomerUiState, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = uiState.phone, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("رقم الهاتف") }, placeholder = { Text("05XXXXXXXX") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
