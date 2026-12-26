package com.trader.salesmanager.ui.customers.details

import com.trader.salesmanager.ui.components.SummaryAndList
import androidx.compose.material.icons.rounded.Lock
import com.trader.salesmanager.ui.free.PaidFeature
import com.trader.salesmanager.ui.free.LocalPlan
import androidx.compose.foundation.lazy.rememberLazyListState
import com.trader.salesmanager.ui.components.HeaderAdd
import com.trader.salesmanager.ui.components.FabRoom
import com.trader.salesmanager.ui.components.AddFab
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.OwedPanel
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.SaleRow
import com.trader.salesmanager.ui.components.panelItems
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.core.util.DateUtils.toDateString
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.theme.appColors

private const val ADD_SALE = "إضافة عملية للزبون"

/**
 * A customer with their debt and transactions. Calling, WhatsApp and the PDF statement belong to the platform.
 */
@Composable
fun CustomerDetailsContent(
    customerId: Long,
    onNavigateUp: () -> Unit,
    onEditCustomer: () -> Unit,
    onAddTransaction: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    viewModel: CustomerDetailsViewModel,
    isExporting: Boolean,
    onExportStatement: (Customer, List<Transaction>) -> Unit,
    onCall: (phone: String) -> Unit,
    onOpenWhatsApp: (url: String) -> Unit,
    messages: @Composable () -> Unit = {}
) {
val uiState by viewModel.uiState.collectAsStateWithLifecycle()
val name = uiState.customer?.name ?: ""
val phone = uiState.customer?.phone ?: ""

// clean phone: keep digits only, strip leading 0
val rawPhone = phone.filter {
    it.isDigit()
}.trimStart('0')
    val unpaid = uiState.transactions.count { !it.isPaid }
    val list = rememberLazyListState()
    val plan = LocalPlan.current
    val exportStatement = { customer: Customer -> plan.use(PaidFeature.EXPORT) { onExportStatement(customer, uiState.transactions) } }
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(name, subtitle = phone.ifEmpty { null }, onNavigateUp = onNavigateUp) {
                HeaderAdd("عملية جديدة", onAddTransaction, description = ADD_SALE)
                // ✅ إخفاء زر التعديل للزبون الزائر (id = -1)
                if (customerId != -1L) {
                    IconButton(onClick = onEditCustomer) { Icon(Icons.Rounded.Edit, "تعديل الزبون", tint = appColors.textSecondary) }
                }
            }
        },
        floatingActionButton = {
            AddFab("عملية جديدة", onAddTransaction, description = ADD_SALE) { !list.canScrollBackward || list.lastScrolledBackward }
        },
        snackbarHost = messages
    ) { padding ->
        SummaryAndList(
            summary = {
                Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (uiState.totalDebt > 0) {
                        OwedPanel("إجمالي الديون", uiState.totalDebt, if (unpaid > 0) "من العمليات غير المدفوعة: ${AppNumberFormat.number(unpaid, "%d")}" else "")
                    } else {
                        Panel {
                            Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = appColors.brand)
                                Text("لا توجد ديون", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    if (rawPhone.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton("اتصال مباشر", Icons.Rounded.Call, { onCall(phone) }, Modifier.weight(1f))
                            uiState.customer?.let { StatementButton(isExporting, Modifier.weight(1f)) { exportStatement(it) } }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton("واتساب 972", Icons.AutoMirrored.Rounded.Chat, { onOpenWhatsApp("https://wa.me/972$rawPhone") }, Modifier.weight(1f))
                            SecondaryButton("واتساب 970", Icons.AutoMirrored.Rounded.Chat, { onOpenWhatsApp("https://wa.me/970$rawPhone") }, Modifier.weight(1f))
                        }
                    } else {
                        uiState.customer?.let { StatementButton(isExporting, Modifier.fillMaxWidth()) { exportStatement(it) } }
                    }
                }
            }, Modifier.padding(padding), list, FabRoom, share = 1f
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("العمليات", style = MaterialTheme.typography.titleMedium)
                    Text("${uiState.transactions.size} عملية", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                }
            }
            panelItems(uiState.transactions, key = { it.id }) { tx ->
                SaleRow(tx.date.toDateString(), tx.paymentMethodName, tx.amount, tx.isPaid, { onTransactionClick(tx.id) })
            }
            if (uiState.transactions.isEmpty() && !uiState.isLoading) {
                item {
                    EmptyState(icon = Icons.Rounded.Receipt, title = "لا توجد عمليات", subtitle = "سجّل أول عملية لهذا الزبون من زر الإضافة")
                }
            }
        }
    }
}

@Composable
private fun StatementButton(isExporting: Boolean, modifier: Modifier, onClick: () -> Unit) =
    SecondaryButton(
        if (isExporting) "جارٍ تحضير الكشف..." else "كشف حساب PDF", if (LocalPlan.current.isFree) Icons.Rounded.Lock else Icons.Rounded.PictureAsPdf, onClick, modifier,
        enabled = !isExporting, busy = isExporting
    )
