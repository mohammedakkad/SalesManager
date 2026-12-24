package com.trader.salesmanager.ui.payments

import androidx.compose.foundation.layout.heightIn
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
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
import androidx.compose.material.icons.filled.Add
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
    var showDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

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
        topBar = { ScreenHeader("طرق الدفع", onNavigateUp = onNavigateUp) },
        bottomBar = {
            BottomActionBar {
                PrimaryButton(
                    "إضافة طريقة دفع", { showDialog = true }, Modifier.fillMaxWidth(), icon = Icons.Default.Add,
                    description = stringResource(Res.string.cd_add_payment_method)
                )
            }
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            panelItems(uiState.methods, key = { it.id }) { method ->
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
