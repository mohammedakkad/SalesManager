package com.trader.salesmanager.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.trader.core.domain.model.DailySales
import com.trader.core.domain.model.TopDebtorCustomer
import com.trader.core.domain.model.TopSellingProduct
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.components.AnimatedCounter
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.SalesTrendChart
import com.trader.salesmanager.ui.components.compactAmount
import com.trader.salesmanager.ui.theme.appColors
import java.util.Calendar

/** Three short figures in one strip; the debt goes to a second line when the width is not enough for all. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun TopIndicatorsRow(
    todaySales: Double,
    todayInvoiceCount: Int,
    totalOutstandingDebt: Double,
    modifier: Modifier = Modifier
) {
    Panel(modifier, padding = 4.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = Modifier.width(if (maxWidth >= 340.dp) maxWidth / 3 else maxWidth / 2)
            FlowRow(Modifier.fillMaxWidth()) {
                Indicator("مبيعات اليوم", todaySales, appColors.textPrimary, cell, "₪ ")
                Indicator("عدد الفواتير اليوم", todayInvoiceCount.toDouble(), appColors.textPrimary, cell)
                Indicator("إجمالي الديون", totalOutstandingDebt, if (totalOutstandingDebt > 0) appColors.owed else appColors.textPrimary, cell, "₪ ")
            }
        }
    }
}

@Composable
private fun Indicator(label: String, value: Double, color: Color, modifier: Modifier, prefix: String = "") {
    Column(modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        AnimatedCounter(value = value, style = MaterialTheme.typography.titleMedium, color = color, decimals = 0, prefix = prefix)
    }
}

@Composable
fun TopProductsCard(
    products: List<TopSellingProduct>,
    modifier: Modifier = Modifier
) {
    Panel(modifier, title = "الأصناف الأكثر مبيعاً", trailing = { Period("أفضل 5 أصناف هذا الشهر") }) {
        if (products.isEmpty()) NothingYet("لا توجد مبيعات أصناف هذا الشهر بعد")
        val most = products.maxOfOrNull { it.quantitySold }?.coerceAtLeast(1.0) ?: 1.0
        products.forEachIndexed { index, product ->
            if (index > 0) RowDivider()
            val share = appColors.brandSoft
            val part = (product.quantitySold / most).toFloat().coerceIn(0f, 1f)
            // The tint behind a row is its share of the best seller.
            Box(Modifier.fillMaxWidth().drawBehind {
                val width = size.width * part
                drawRoundRect(share, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f, 4.dp.toPx()), Size(width, size.height - 8.dp.toPx()), CornerRadius(5.dp.toPx()))
            }) { NameAndValue(product.productName, "${formatQuantity(product.quantitySold)} مباع", appColors.textPrimary, Modifier.padding(horizontal = 8.dp)) }
        }
    }
}

@Composable
fun TopDebtorsCard(
    customers: List<TopDebtorCustomer>,
    onCustomerClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Panel(modifier, title = "أعلى الزبائن مديونية", trailing = { Period("أكبر 5 أرصدة غير مدفوعة") }) {
        if (customers.isEmpty()) NothingYet("لا توجد ديون مستحقة حالياً")
        customers.forEachIndexed { index, customer ->
            if (index > 0) RowDivider()
            NameAndValue(
                customer.customerName, "₪ ${formatAmount(customer.totalDebt)}", appColors.owed,
                Modifier.clickable { onCustomerClick(customer.customerId) }
            )
        }
    }
}

@Composable
private fun NameAndValue(name: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor)
    }
}

@Composable
private fun Period(text: String) = Text(text, style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)

@Composable
private fun NothingYet(text: String) =
    Text(text, Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)

@Composable
fun SalesChartCard(
    sales: List<DailySales>,
    modifier: Modifier = Modifier
) {
    val labels = remember(sales) { sales.map { arabicDayName(it.dayStartMillis) } }
    val values = remember(sales) { sales.map { it.totalSales } }
    val accessibleValues = remember(sales, labels) {
        "المبيعات خلال 7 أيام: " + if (sales.isEmpty()) "لا توجد بيانات" else
            sales.mapIndexed { index, day ->
                "${labels[index]}: ${AppNumberFormat.number(day.totalSales, "%.2f")}"
            }.joinToString("; ")
    }
    Panel(modifier, title = "المبيعات خلال 7 أيام", trailing = { Period("إجمالي المبيعات اليومية") }) {
        SalesTrendChart(
            values = values,
            labels = labels,
            amountLabel = ::compactAmount,
            description = accessibleValues,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .height(190.dp)
        )
    }
}

private fun arabicDayName(timeMillis: Long): String {
    val day = Calendar.getInstance().apply { this.timeInMillis = timeMillis }
        .get(Calendar.DAY_OF_WEEK)
    return when (day) {
        Calendar.SATURDAY -> "السبت"
        Calendar.SUNDAY -> "الأحد"
        Calendar.MONDAY -> "الاثنين"
        Calendar.TUESDAY -> "الثلاثاء"
        Calendar.WEDNESDAY -> "الأربعاء"
        Calendar.THURSDAY -> "الخميس"
        else -> "الجمعة"
    }
}

private fun formatAmount(value: Double): String =
    AppNumberFormat.number(value, "%,.0f")

private fun formatQuantity(value: Double): String =
    if (value % 1.0 == 0.0) {
        AppNumberFormat.number(value, "%,.0f")
    } else {
        AppNumberFormat.number(value, "%,.1f")
    }
