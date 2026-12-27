package com.trader.salesmanager.ui.payments

import androidx.compose.runtime.saveable.rememberSaveable
import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.components.HeaderAdd
import com.trader.salesmanager.ui.components.FabRoom
import com.trader.salesmanager.ui.components.AddFab
import androidx.compose.foundation.layout.heightIn
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.panelItems
import com.trader.salesmanager.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_add_payment_method
import com.trader.salesmanager.sharedui.resources.cd_delete_payment_method
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentMethodsScreen(onNavigateUp: () -> Unit, viewModel: PaymentMethodsViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val columns = listColumns
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false; newName = "" },
            title = { Text("إضافة طريقة دفع") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("الاسم") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { viewModel.addMethod(newName); showDialog = false; newName = "" }) { Text("إضافة") } },
            dismissButton = { TextButton(onClick = { showDialog = false; newName = "" }) { Text("إلغاء") } }
        )
    }

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("طرق الدفع", onNavigateUp = onNavigateUp) {
                HeaderAdd("إضافة طريقة دفع", { showDialog = true }, description = stringResource(Res.string.cd_add_payment_method))
            }
        },
        floatingActionButton = { AddFab("إضافة طريقة دفع", { showDialog = true }, description = stringResource(Res.string.cd_add_payment_method)) }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = FabRoom)) {
            panelItems(uiState.methods, key = { it.id }, columns) { method ->
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(method.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { viewModel.deleteMethod(method) }) {
                        Icon(Icons.Default.Delete, stringResource(Res.string.cd_delete_payment_method), tint = appColors.textSecondary)
                    }
                }
            }
        }
    }
}
