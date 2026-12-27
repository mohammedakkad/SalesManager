package com.trader.salesmanager.ui.customers.list

import com.trader.salesmanager.ui.components.listTop
import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.free.LocalPlan
import androidx.compose.foundation.lazy.rememberLazyListState
import com.trader.salesmanager.ui.components.HeaderAdd
import com.trader.salesmanager.ui.components.FabRoom
import com.trader.salesmanager.ui.components.AddFab
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.panelItems
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_delete_customer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.SyncStatus
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.ModernSearchBar
import com.trader.salesmanager.ui.theme.appColors

private const val ADD = "إضافة زبون"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomersScreen(
    onNavigateUp: () -> Unit,
    onCustomerClick: (Long) -> Unit,
    onAddCustomer: () -> Unit,
    showNavigateUp: Boolean = true,
    viewModel: CustomersViewModel
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()
    // While customers are being sent, only the number of those left changes.
    val uiState by remember(state) { derivedStateOf { state.value.copy(pendingSyncCount = 0) } }
    val pending = remember(state) { derivedStateOf { state.value.pendingSyncCount } }
    val deleteConfirm by viewModel.deleteConfirm.collectAsStateWithLifecycle()

    // ✅ dialog حذف ذكي — يعرض عدد العمليات المرتبطة
    deleteConfirm?.let { state ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            icon = {
                Icon(Icons.Rounded.DeleteForever, null, tint = appColors.owed)
            },
            title = {
                Text("حذف الزبون", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.transactionCount > 0) {
                        // ⚠️ تحذير واضح عند وجود عمليات
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.owed.copy(alpha = 0.1f)
                        ) {
                            Row(
                                Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Warning, null,
                                    tint = appColors.owed, modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    "يملك ${state.transactionCount} عملية مرتبطة",
                                    color = appColors.owed,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Text(
                        if (state.transactionCount > 0)
                            "حذف \"${state.customer.name}\" سيجعل عملياته تظهر بدون اسم زبون."
                        else
                            "هل تريد حذف \"${state.customer.name}\" نهائياً؟"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.owedFill)
                ) {
                    Text(if (state.transactionCount > 0) "حذف رغم ذلك" else "حذف")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = viewModel::dismissDelete) {
                    Text("إلغاء")
                }
            },
            shape = RoundedCornerShape(12.dp)
        )
    }

    val wide = LocalWideLayout.current
    val list = rememberLazyListState()
    val columns = listColumns
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(
                "الزبائن", subtitle = "${uiState.customers.size} زبون", onNavigateUp = onNavigateUp.takeIf { showNavigateUp && !wide },
                field = { ModernSearchBar(uiState.searchQuery, viewModel::updateSearch, it, "بحث بالاسم...") }
            ) {
                if (LocalPlan.current.syncs) PendingTag { pending.value }
                HeaderAdd(ADD, onAddCustomer, Icons.Rounded.PersonAdd)
            }
        },
        floatingActionButton = { AddFab(ADD, onAddCustomer, Icons.Rounded.PersonAdd) { !list.canScrollBackward || list.lastScrolledBackward } }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val customers = uiState.customers
            when {
                uiState.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = appColors.brand) }
                customers.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(icon = Icons.Rounded.People, title = "لا يوجد زبائن بعد", subtitle = "أضف أول زبون لتسجّل له العمليات والديون")
                }
                else -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 16.dp, top = listTop, end = 16.dp, bottom = FabRoom)) {
                    panelItems(customers, key = { it.id }, columns) { customer ->
                        CustomerRow(customer, { onCustomerClick(customer.id) }, { viewModel.requestDelete(customer) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingTag(count: () -> Int) {
    val left = count()
    if (left > 0) Tag("جاري رفع $left", appColors.warning, appColors.warningSoft)
}

@Composable
private fun CustomerRow(customer: Customer, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(customer.name.ifBlank { "—" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (customer.phone.isNotEmpty()) customer.phone else "اضغط لعرض التفاصيل",
                style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
            )
        }
        if (customer.syncStatus == SyncStatus.PENDING && LocalPlan.current.syncs) Tag("جاري المزامنة", appColors.warning, appColors.warningSoft)
        // ✅ إخفاء زر الحذف للزبون الزائر (id = -1)
        if (customer.id != -1L) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, stringResource(Res.string.cd_delete_customer), tint = appColors.textSubtle)
            }
        }
    }
}
