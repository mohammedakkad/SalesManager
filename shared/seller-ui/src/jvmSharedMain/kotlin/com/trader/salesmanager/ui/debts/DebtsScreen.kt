package com.trader.salesmanager.ui.debts

import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.OwedPanel
import com.trader.salesmanager.ui.components.panelItems
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.theme.appColors

@Composable
fun DebtsScreen(
    onNavigateUp: () -> Unit,
    onCustomerClick: (Long) -> Unit,
    showNavigateUp: Boolean = true,
    viewModel: DebtsViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("الديون", subtitle = "${uiState.debts.size} زبون عليه دين", onNavigateUp = onNavigateUp.takeIf { showNavigateUp && !LocalWideLayout.current })
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = appColors.brand)
                uiState.debts.isEmpty() -> EmptyState(
                    icon = Icons.Rounded.CheckCircle, title = "لا توجد ديون 🎉", subtitle = "جميع الزبائن سددوا ديونهم",
                    modifier = Modifier.align(Alignment.Center)
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    item {
                        OwedPanel("إجمالي الديون", uiState.debts.sumOf { it.debt }, "", Modifier.padding(bottom = 16.dp))
                    }
                    panelItems(uiState.debts, key = { it.customer.id }) { DebtRow(it.customer.name, it.debt) { onCustomerClick(it.customer.id) } }
                }
            }
        }
    }
}

@Composable
private fun DebtRow(name: String, debt: Double, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text(AppNumberFormat.number(debt, "%.2f"), Modifier.widthIn(min = 80.dp), style = MaterialTheme.typography.titleMedium, color = appColors.owed)
    }
}
