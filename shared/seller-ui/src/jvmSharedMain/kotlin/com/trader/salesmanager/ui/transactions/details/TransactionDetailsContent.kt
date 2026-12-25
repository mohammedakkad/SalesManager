package com.trader.salesmanager.ui.transactions.details

import androidx.compose.material.icons.rounded.Lock
import com.trader.salesmanager.ui.free.PaidFeature
import com.trader.salesmanager.ui.free.LocalPlan
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.FactRow
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.components.hatched
import com.trader.core.domain.model.PaymentType
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_delete_transaction
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.ReturnSummary
import com.trader.core.util.DateUtils.toDateTimeString
import com.trader.salesmanager.ui.components.StatusChip
import com.trader.salesmanager.ui.inventory.invoice.formatAmount
import com.trader.salesmanager.ui.inventory.invoice.formatQty
import com.trader.salesmanager.ui.theme.appColors

/** What the PDF of an invoice is made for. */
enum class InvoiceExportAction {
    SHARE,
    PRINT
}

/** A sale with its products and returns. The PDF, the printer and sharing as text belong to the platform. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailsContent(
    transactionId: Long,
    onNavigateUp: () -> Unit,
    onEdit: (Long) -> Unit,
    onNavigateToReturn: (Long) -> Unit,
    viewModel: TransactionDetailsViewModel,
    isExporting: Boolean,
    exportAction: InvoiceExportAction?,
    onExportPdf: (InvoiceExportAction, TransactionDetailsUiState) -> Unit,
    onShareText: (TransactionDetailsUiState) -> Unit,
    messages: @Composable () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeleteDialog by remember {
        mutableStateOf(false)
    }
    // الانتقال للخلف فور اكتمال الحذف
    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted) onNavigateUp()
    }

    // ✅ تحديث بيانات الإرجاع عند العودة لهذه الشاشة (بعد popBackStack)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.currentStateFlow.collect {
            state ->
            if (state == Lifecycle.State.RESUMED) {
                viewModel.refreshReturnSummary()
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = {
                showDeleteDialog = false
            },
            icon = {
                Icon(Icons.Rounded.DeleteForever, null, tint = appColors.owed)
            },
            title = {
                Text("حذف العملية", fontWeight = FontWeight.Bold)
            },
            text = {
                Text("هل تريد حذف هذه العملية؟")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.delete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.owedFill)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showDeleteDialog = false
                }) {
                    Text("إلغاء")
                }
            },
            shape = RoundedCornerShape(12.dp)
        )
    }

    val t = uiState.transaction
    if (t == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            CircularProgressIndicator(color = appColors.brand)
        }
        return
    }

    val hasReturn = t.isFullyReturned || t.isPartiallyReturned
    Scaffold(
        snackbarHost = messages,
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("تفاصيل العملية", onNavigateUp = onNavigateUp) {
                // ✅ دفاعي — يعتمد على hasItems أو وجود أصناف فعلية: قيمة hasItems في DB قد تكون خاطئة
                if (t.hasItems || uiState.invoiceItems.isNotEmpty()) {
                    IconButton(onClick = { onNavigateToReturn(transactionId) }) {
                        Icon(Icons.AutoMirrored.Rounded.AssignmentReturn, "مرتجع", tint = appColors.textSecondary)
                    }
                }
                IconButton(onClick = { onEdit(transactionId) }) { Icon(Icons.Rounded.Edit, "تعديل العملية", tint = appColors.textSecondary) }
                IconButton(onClick = { showDeleteDialog = true }) {
                    Icon(Icons.Rounded.Delete, stringResource(Res.string.cd_delete_transaction), tint = appColors.owed)
                }
            }
        },
        bottomBar = {
            val ready = !isExporting && uiState.isItemsLoaded
            val plan = LocalPlan.current
            val export = { action: InvoiceExportAction -> plan.use(PaidFeature.EXPORT) { onExportPdf(action, uiState) } }
            BottomActionBar {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(
                        "طباعة", if (plan.isFree) Icons.Rounded.Lock else Icons.Rounded.Print, { export(InvoiceExportAction.PRINT) }, Modifier.weight(1f), ready,
                        isExporting && exportAction == InvoiceExportAction.PRINT
                    )
                    SecondaryButton("مشاركة نصية سريعة", Icons.AutoMirrored.Rounded.Chat, { onShareText(uiState) }, Modifier.weight(1.5f), ready)
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    "مشاركة PDF", { export(InvoiceExportAction.SHARE) }, Modifier.fillMaxWidth(), ready,
                    if (plan.isFree) Icons.Rounded.Lock else Icons.Rounded.Share
                )
            }
        }
    ) { padding ->
    LazyColumn(
        Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .then(if (t.isPaid) Modifier.background(appColors.cardBackground) else Modifier.hatched()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // ✅ المبلغ الأصلي مشطوب إذا حدث إرجاع
                if (t.hasAnyReturn && t.amountChanged) {
                    Text(
                        "₪${t.originalAmount.formatAmount()}", color = appColors.textSubtle,
                        style = MaterialTheme.typography.titleMedium, textDecoration = TextDecoration.LineThrough
                    )
                }
                Text(
                    "₪${t.amount.formatAmount()}", color = if (t.isPaid) appColors.textPrimary else appColors.owed,
                    style = MaterialTheme.typography.displayLarge, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 44.sp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (t.isPaid) StatusChip(isPaid = true) else Tag("غير مدفوع", Color.White, appColors.owedFill)
                    if (hasReturn) Tag(if (t.isFullyReturned) "↩ مرتجع كامل" else "↩ مرتجع جزئي", appColors.textSecondary, appColors.surfaceVariant)
                }
            }
        }

        item {
            Panel {
                val type = when (t.paymentType) {
                    PaymentType.CASH -> "كاش"
                    PaymentType.DEBT -> "دين"
                    PaymentType.BANK -> "بنك"
                    PaymentType.WALLET -> "محفظة"
                    PaymentType.OTHER -> "أخرى"
                }
                val facts = listOf(
                    "الزبون" to t.customerName.ifBlank { "—" }, "طريقة الدفع" to t.paymentMethodName.ifEmpty { "غير محدد" },
                    "التاريخ" to t.date.toDateTimeString(), "نوع الدفع" to type
                ) + if (t.note.isNotEmpty()) listOf("ملاحظة" to t.note) else emptyList()
                facts.forEachIndexed { index, (label, value) ->
                    if (index > 0) RowDivider()
                    FactRow(label, value)
                }
            }
        }

        // ── أصناف الفاتورة ────────────────────────────────────────
        if (uiState.invoiceItems.isNotEmpty()) {
            item {
                Panel(title = "أصناف الفاتورة") {
                    Column(Modifier.fillMaxWidth()) {
                        uiState.invoiceItems.forEachIndexed {
                            index, item ->
                            InvoiceItemRow(
                                item = item,
                                returnSummary = uiState.returnSummary
                            )
                            if (index < uiState.invoiceItems.lastIndex)
                                HorizontalDivider(color = appColors.divider)
                        }
                        HorizontalDivider(color = appColors.border, thickness = 1.dp)
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val itemsTotal = uiState.invoiceItems.sumOf {
                                it.totalPrice
                            }
                            val baseAmount = (t.originalAmount - itemsTotal).coerceAtLeast(0.0)
                            val hasReturn = uiState.returnSummary.totalRefunded > 0

                            // مبلغ إضافي (عملية بدون أصناف أُضيفت لاحقاً)
                            if (baseAmount > 0.001) {
                                TotalsRow("مجموع الأصناف",
                                    "₪${itemsTotal.formatAmount()}", appColors.textSubtle)
                                TotalsRow("مبلغ إضافي",
                                    "₪${baseAmount.formatAmount()}", appColors.textSubtle)
                                HorizontalDivider(color = appColors.divider,
                                    modifier = Modifier.padding(vertical = 2.dp))
                            }

                            // ✅ قسم الإرجاع — مُفصَّل وواضح
                            if (hasReturn) {
                                // إجمالي قبل الإرجاع
                                TotalsRow(
                                    label = "إجمالي الأصناف",
                                    value = "₪${itemsTotal.formatAmount()}",
                                    valueColor = appColors.textSubtle,
                                    strikethrough = true
                                )
                                // المبلغ المرتجع — الكمية والمبلغ منفصلان
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Undo, null,
                                            tint = appColors.owed, modifier = Modifier.size(14.dp))
                                        Text("مرتجع",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = appColors.owed)
                                    }
                                    Text(
                                        // ✅ فصل الكمية عن العملة
                                        "- ₪${uiState.returnSummary.totalRefunded.formatAmount()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = appColors.owed,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                HorizontalDivider(color = appColors.divider,
                                    modifier = Modifier.padding(vertical = 2.dp))
                            }

                            // ✅ الإجمالي النهائي دائماً من t.amount
                            Row(Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("الإجمالي",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "₪${t.amount.formatAmount()}",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun InvoiceItemRow(item: InvoiceItem, returnSummary: ReturnSummary) {
    val returnedQty = returnSummary.returnedByUnit[item.unitId] ?: 0.0
    val isFullReturn = returnedQty >= item.quantity && returnedQty > 0
    val isPartReturn = returnedQty > 0 && returnedQty < item.quantity
    val netQty = (item.quantity - returnedQty).coerceAtLeast(0.0)

    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // اسم الصنف + badge الإرجاع
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.productName,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isFullReturn) appColors.textSubtle else appColors.textPrimary)

                // ✅ Badge حالة الإرجاع
                if (isFullReturn || isPartReturn) {
                    val badgeText = if (isFullReturn) "مرتجع كامل"
                    else "أُرجع ${returnedQty.formatQty()}"
                    Tag(badgeText, appColors.textSecondary, appColors.surfaceVariant)
                }
            }

            // ✅ الكمية: مشطوبة إذا تغيّرت + الكمية المتبقية
            if (isFullReturn || isPartReturn) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    // الكمية الأصلية مشطوبة
                    Text(
                        "${item.quantity.formatQty()} ${item.unitLabel}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDecoration = TextDecoration.LineThrough
                        ),
                        color = appColors.textSubtle
                    )
                    if (!isFullReturn) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null,
                            tint = appColors.textSubtle, modifier = Modifier.size(10.dp))
                        Text("${netQty.formatQty()} ${item.unitLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors.textPrimary,
                            fontWeight = FontWeight.SemiBold)
                    }
                    Text("× ₪${item.pricePerUnit.formatAmount()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textSubtle)
                }
            } else {
                Text("${item.quantity.formatQty()} ${item.unitLabel}  ×  ₪${item.pricePerUnit.formatAmount()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors.textSubtle)
            }
        }

        // ✅ السعر الصافي — مشطوب إذا تغيّر
        Column(horizontalAlignment = Alignment.End) {
            if (isPartReturn) {
                Text("₪${item.totalPrice.formatAmount()}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        textDecoration = TextDecoration.LineThrough
                    ),
                    color = appColors.textSubtle)
                Text("₪${(netQty * item.pricePerUnit).formatAmount()}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors.owed)
            } else {
                Text("₪${item.totalPrice.formatAmount()}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isFullReturn) appColors.textSubtle else appColors.textPrimary,
                    textDecoration = if (isFullReturn) TextDecoration.LineThrough else null)
            }
        }
    }
}

@Composable
private fun TotalsRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    strikethrough: Boolean = false
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label,
            style = MaterialTheme.typography.bodySmall,
            color = appColors.textSubtle)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            textDecoration = if (strikethrough) TextDecoration.LineThrough else null
        )
    }
}
