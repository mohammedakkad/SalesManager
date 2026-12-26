package com.trader.salesmanager.ui.employees

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.components.HeaderAdd
import com.trader.salesmanager.ui.components.FabRoom
import com.trader.salesmanager.ui.components.AddFab
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.SegmentedChoice
import com.trader.salesmanager.ui.components.panelItems
import com.trader.salesmanager.ui.components.Tag
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.Employee
import com.trader.core.domain.model.EmployeeRole
import com.trader.salesmanager.ui.theme.appColors
import kotlinx.coroutines.launch

/** The people who may use this store: adding one opens a sheet, deleting one asks first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeManagementScreen(
    onNavigateUp: () -> Unit,
    viewModel: EmployeeManagementViewModel
) {
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()

    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val columns = listColumns
    var showSheet by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Employee?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                EmployeeManagementEvent.EmployeeAdded -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    showSheet = false
                    snackbarHostState.showSnackbar("تمت إضافة الموظف بنجاح")
                }
                EmployeeManagementEvent.EmployeeDeleted -> {
                    snackbarHostState.showSnackbar("تم حذف الموظف")
                }
                is EmployeeManagementEvent.Failure -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    val add = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); showSheet = true }
    Scaffold(
        topBar = { ScreenHeader("إدارة الموظفين", onNavigateUp = onNavigateUp) { HeaderAdd("إضافة موظف", add) } },
        floatingActionButton = { AddFab("إضافة موظف", add) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (employees.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyState(Icons.Rounded.Person, "لا يوجد موظفون بعد", "اضغط على زر الإضافة لإنشاء أول موظف")
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = FabRoom)) {
                panelItems(employees, key = { it.id }, columns) { EmployeeRow(it) { pendingDelete = it } }
            }
        }
    }

    // ── Add-employee bottom sheet ────────────────────────────────
    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                showSheet = false
                viewModel.resetForm()
            },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            AddEmployeeSheetContent(
                form = form,
                onNameChange = viewModel::onNameChange,
                onPinChange = viewModel::onPinChange,
                onRoleChange = viewModel::onRoleChange,
                onSubmit = viewModel::submit,
                onCancel = {
                    scope.launch { sheetState.hide() }
                    showSheet = false
                    viewModel.resetForm()
                }
            )
        }
    }

    // ── Delete confirmation ──────────────────────────────────────
    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("حذف الموظف") },
            text = {
                Text("هل أنت متأكد أنك تريد حذف \"${target.name}\"؟ لا يمكن التراجع.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(target)
                        pendingDelete = null
                    }
                ) { Text("حذف", color = appColors.owed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun EmployeeRow(employee: Employee, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(employee.name.ifBlank { "?" }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        when (employee.role) {
            EmployeeRole.ADMIN -> Tag("مدير", appColors.brand, appColors.brandSoft)
            EmployeeRole.CASHIER -> Tag("كاشير", appColors.textSecondary, appColors.surfaceVariant)
        }
        IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, "حذف", tint = appColors.textSecondary) }
    }
}

@Composable
private fun AddEmployeeSheetContent(
    form: AddEmployeeForm,
    onNameChange: (String) -> Unit,
    onPinChange: (String) -> Unit,
    onRoleChange: (EmployeeRole) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit
) {
    val nameError by remember(form) {
        derivedStateOf { form.error == AddEmployeeError.NAME_BLANK }
    }
    val pinError by remember(form) {
        derivedStateOf {
            form.error == AddEmployeeError.PIN_INVALID ||
                form.error == AddEmployeeError.PIN_TAKEN
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState()) // a phone held sideways is lower than the form
            .padding(horizontal = 22.dp)
            .padding(bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "إضافة موظف جديد",
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )

        OutlinedTextField(
            value = form.name,
            onValueChange = onNameChange,
            label = { Text("اسم الموظف") },
            singleLine = true,
            isError = nameError,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp)
        )

        OutlinedTextField(
            value = form.pin,
            onValueChange = onPinChange,
            label = { Text("رمز PIN (4 أرقام)") },
            singleLine = true,
            isError = pinError,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp)
        )

        AnimatedVisibility(
            visible = form.error != AddEmployeeError.NONE,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Text(
                text = when (form.error) {
                    AddEmployeeError.NAME_BLANK -> "الاسم قصير جداً"
                    AddEmployeeError.PIN_INVALID -> "رمز PIN يجب أن يكون 4 أرقام"
                    AddEmployeeError.PIN_TAKEN -> "هذا الرمز مستخدم بالفعل"
                    AddEmployeeError.NONE -> ""
                },
                color = appColors.owed,
                fontSize = 12.sp
            )
        }

        Text(
            text = "الدور",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )

        SegmentedChoice(listOf(EmployeeRole.ADMIN to "مدير", EmployeeRole.CASHIER to "كاشير"), form.role, onRoleChange)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("إلغاء") }
            PrimaryButton("حفظ", onSubmit, Modifier.weight(2f), enabled = form.canSubmit, busy = form.submitting)
        }
    }
}
