package com.trader.salesmanager.ui.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trader.core.domain.model.DebtAging
import com.trader.core.domain.model.Transaction
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.components.BigAmount
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.FactRow
import com.trader.salesmanager.ui.components.MoneySplitBar
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.SegmentedChoice
import com.trader.salesmanager.ui.components.compactAmount
import com.trader.salesmanager.ui.inventory.invoice.formatAmount
import com.trader.salesmanager.ui.theme.appColors
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

private val MONTHS = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)

/** Which days the page is about: a day, a week or a month, and how far back. Everything about the period follows it. */
@Composable
internal fun PeriodControls(
    period: ReportPeriod, name: String, isRunning: Boolean, onPeriod: (ReportPeriod) -> Unit, onEarlier: () -> Unit, onLater: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SegmentedChoice(listOf(ReportPeriod.TODAY to "اليوم", ReportPeriod.WEEK to "الأسبوع", ReportPeriod.MONTH to "الشهر"), period, onPeriod)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onEarlier) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "الفترة السابقة", tint = appColors.textPrimary) }
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            IconButton(onClick = onLater, enabled = !isRunning) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "الفترة التالية", tint = if (isRunning) appColors.border else appColors.textPrimary)
            }
        }
    }
}

internal fun periodTitle(period: ReportPeriod, start: Long, end: Long): String = when (period) {
    ReportPeriod.TODAY -> AppNumberFormat.formatDate("EEEE d MMMM yyyy", start)
    ReportPeriod.WEEK -> {
        val sameMonth = AppNumberFormat.formatDate("MM", start) == AppNumberFormat.formatDate("MM", end)
        "من ${AppNumberFormat.formatDate(if (sameMonth) "d" else "d MMMM", start)} إلى ${AppNumberFormat.formatDate("d MMMM yyyy", end)}"
    }
    ReportPeriod.MONTH -> AppNumberFormat.formatDate("MMMM yyyy", start)
}

@Composable
internal fun Sales(total: Double, paid: Double, unpaid: Double, count: Int, before: Double?, beforeName: String) {
    Column {
        Text("إجمالي المبيعات", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        BigAmount(total)
        if (count > 0) {
            Text("${AppNumberFormat.number(count, "%d")} عملية", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        }
        if (before != null) Comparison(total, before, beforeName, Modifier.padding(top = 6.dp))
        if (paid > 0 || unpaid > 0) MoneySplitBar(paid, unpaid, Modifier.padding(top = 12.dp))
    }
}

/** A running period is only compared with the same stretch of the one before it. */
internal fun earlierName(period: ReportPeriod, back: Int): String = when (period) {
    ReportPeriod.TODAY -> if (back == 0) "أمس حتى مثل هذا الوقت" else "اليوم الذي قبله"
    ReportPeriod.WEEK -> if (back == 0) "الأسبوع الماضي حتى مثل هذا الوقت" else "الأسبوع الذي قبله"
    ReportPeriod.MONTH -> if (back == 0) "الشهر الماضي حتى مثل هذا الوقت" else "الشهر الذي قبله"
}

@Composable
private fun Comparison(now: Double, before: Double, name: String, modifier: Modifier = Modifier) {
    if (now <= 0 && before <= 0) return
    val change = if (before > 0) ((now - before) / before * 100).roundToInt() else null
    val size = change?.let { AppNumberFormat.number(abs(it), "%,d") + "٪" }
    val (icon, text) = when {
        change == null -> Icons.AutoMirrored.Rounded.TrendingUp to if (name.startsWith("أمس")) "لا مبيعات $name" else "لا مبيعات في $name"
        change > 0 -> Icons.AutoMirrored.Rounded.TrendingUp to "أعلى بنسبة $size من $name (${figure(before)})"
        change < 0 -> Icons.AutoMirrored.Rounded.TrendingDown to "أقل بنسبة $size من $name (${figure(before)})"
        else -> Icons.AutoMirrored.Rounded.TrendingFlat to "مثل $name (${figure(before)})"
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = appColors.textPrimary)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun Figures(state: ReportsUiState) {
    val colors = appColors
    val days = state.bars.count { it.start != null && it.count > 0 }
    Panel(title = "أرقام الفترة") {
        FactRow("صافي الربح", figure(state.netProfit), valueColor = if (state.netProfit < 0) colors.owed else colors.brand)
        if (state.totalAmount > 0) {
            RowDivider()
            FactRow("نسبة الربح من المبيعات", percent(state.netProfit, state.totalAmount))
        }
        if (state.txCount > 0) {
            RowDivider()
            FactRow("متوسط العملية", figure((state.paidAmount + state.unpaidAmount) / state.txCount))
        }
        if (days > 1) {
            RowDivider()
            FactRow("متوسط يوم البيع", figure((state.paidAmount + state.unpaidAmount) / days))
        }
        state.earlier?.takeIf { it.profit != 0.0 }?.let {
            RowDivider()
            FactRow("الربح السابق للمدة نفسها", figure(it.profit))
        }
    }
}

@Composable
internal fun ChartPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Panel(title = title) { Column(Modifier.padding(vertical = 8.dp), content = content) }
}

@Composable
internal fun PaymentShares(shares: List<PaymentShare>) {
    val total = shares.sumOf { it.amount }
    ChartPanel("توزيع طرق الدفع") {
        Column(Modifier.semantics { contentDescription = "طرق الدفع: " + shares.joinToString("; ") { "${it.name}: ${it.amount.formatAmount()}" } }) {
            shares.forEach { MeterRow(it.name, figure(it.amount), if (total > 0) (it.amount / total).toFloat() else 0f, if (it.name == ON_CREDIT) appColors.owed else appColors.brand, percent(it.amount, total)) }
        }
    }
}

@Composable
internal fun RankPanel(title: String, customers: List<CustomerRank>, whole: Double, color: Color) {
    val most = customers.maxOf { it.amount }.takeIf { it > 0 } ?: 1.0
    ChartPanel(title) { customers.forEach { MeterRow(it.name.ifBlank { "—" }, figure(it.amount), (it.amount / most).toFloat(), color, percent(it.amount, whole)) } }
}

@Composable
internal fun DayParts(title: String, analysis: TimeOfDayAnalysis) {
    val slots = listOf("الصباح" to analysis.morningTotal, "الظهيرة" to analysis.afternoonTotal, "المساء" to analysis.eveningTotal)
    val total = slots.sumOf { it.second }
    ChartPanel(title) {
        slots.forEach { (label, value) -> MeterRow(label, figure(value), if (total > 0) (value / total).toFloat() else 0f, appColors.brand, percent(value, total)) }
    }
}

@Composable
internal fun Debts(debts: DebtAging) {
    val rows = listOf(
        Triple("أقل من أسبوع", debts.lessThanWeekAmount, debts.lessThanWeekCount),
        Triple("أسبوع إلى شهر", debts.oneWeekToOneMonthAmount, debts.oneWeekToOneMonthCount),
        Triple("شهر إلى 3 أشهر", debts.oneMonthToThreeMonthsAmount, debts.oneMonthToThreeMonthsCount),
        Triple("أكثر من 3 أشهر", debts.moreThanThreeMonthsAmount, debts.moreThanThreeMonthsCount)
    )
    val most = rows.maxOf { it.second }.takeIf { it > 0 } ?: 1.0
    ChartPanel("تحليل أعمار الديون") {
        FactRow("كل الديون الآن", figure(debts.totalAmount), valueColor = if (debts.totalAmount > 0) appColors.owed else appColors.textPrimary)
        rows.forEach { (label, amount, count) ->
            MeterRow("$label (${AppNumberFormat.number(count, "%d")})", figure(amount), (amount / most).toFloat(), appColors.owed, percent(amount, debts.totalAmount))
        }
    }
}

@Composable
internal fun Stock(state: ReportsUiState) = Panel(title = "المخزون الآن") {
    FactRow("قيمة المخزون", figure(state.inventorySaleValue))
    RowDivider()
    FactRow("تكلفة المخزون", figure(state.inventoryCostValue))
    RowDivider()
    FactRow("الربح إن بيع كله", figure(state.inventorySaleValue - state.inventoryCostValue))
}

/** The month of the calendar, and the report file about the same month. */
@Composable
internal fun MonthPanel(
    state: ReportsUiState, onDayClick: (Int) -> Unit, onPrev: () -> Unit, onNext: () -> Unit, isExporting: Boolean, exportAction: ReportExportAction?,
    onExportPdf: (ReportExportAction) -> Unit
) {
    val month = state.calendarMonth
    val year = state.calendarYear
    val most = state.dayTotals.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val calendar = Calendar.getInstance().apply { clear(); set(year, month, 1) }
    val days = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
    val before = calendar.get(Calendar.DAY_OF_WEEK) - 1 // Sunday is the first column
    val today = Calendar.getInstance().run { if (get(Calendar.MONTH) == month && get(Calendar.YEAR) == year) get(Calendar.DAY_OF_MONTH) else 0 }

    Panel {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "الشهر السابق") }
            Text(MONTHS[month], style = MaterialTheme.typography.titleMedium)
            Text(AppNumberFormat.number(year, "%d"), Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.titleMedium, color = appColors.textSecondary)
            IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "الشهر التالي") }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("أح", "إث", "ثل", "أر", "خم", "جم", "سب").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary, textAlign = TextAlign.Center)
            }
        }
        for (week in 0 until (before + days + 6) / 7) Row(Modifier.fillMaxWidth()) {
            for (column in 0 until 7) {
                val day = week * 7 + column - before + 1
                if (day !in 1..days) Spacer(Modifier.weight(1f))
                else CalendarDay(day, state.dayTotals[day], most, day == state.selectedDay, day == today, Modifier.weight(1f)) { onDayClick(day) }
            }
        }
        Text(
            "تقرير ${MONTHS[month]}: المبيعات والأرباح والديون والمخزون في ملف واحد.", Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
        )
        Row(Modifier.padding(top = 8.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val ready = !isExporting && state.isMonthlyReportReady
            SecondaryButton(
                "مشاركة PDF", Icons.Rounded.Share, { onExportPdf(ReportExportAction.SHARE) }, Modifier.weight(1f), ready,
                busy = isExporting && exportAction == ReportExportAction.SHARE
            )
            SecondaryButton(
                "طباعة", Icons.Rounded.Print, { onExportPdf(ReportExportAction.PRINT) }, Modifier.weight(1f), ready,
                busy = isExporting && exportAction == ReportExportAction.PRINT
            )
        }
    }
}

/** A day with its sales: the more there were, the stronger the ground. */
@Composable
private fun CalendarDay(day: Int, total: Double?, most: Double, isSelected: Boolean, isToday: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = appColors
    Column(
        modifier.padding(1.5.dp).clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    isSelected -> colors.brandFill
                    total != null -> colors.brand.copy(alpha = .10f + (total / most).toFloat().coerceIn(0f, 1f) * .28f)
                    else -> Color.Transparent
                }
            ).clickable(onClick = onClick).heightIn(min = 46.dp).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(
            AppNumberFormat.number(day, "%d"), style = MaterialTheme.typography.labelMedium,
            color = if (isSelected) Color.White else if (isToday) colors.brand else colors.textPrimary,
            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal
        )
        if (total != null) Text(
            compactAmount(total), color = if (isSelected) Color.White else colors.textPrimary, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp)
        )
    }
}

@Composable
internal fun SelectedDay(state: ReportsUiState, day: Int, onViewTransactions: (Long) -> Unit) {
    val (total, paid, unpaid) = state.selectedDaySummary
    val sales: List<Transaction> = state.selectedDayTransactions
    val start = remember(state.calendarYear, state.calendarMonth, day) {
        Calendar.getInstance().apply { clear(); set(state.calendarYear, state.calendarMonth, day) }.timeInMillis
    }
    Panel(title = AppNumberFormat.formatDate("EEEE d MMMM yyyy", start)) {
        if (sales.isEmpty()) {
            EmptyState(Icons.Rounded.EventBusy, "لا توجد عمليات في هذا اليوم", "")
            return@Panel
        }
        FactRow("الإجمالي", figure(total))
        MoneySplitBar(paid, unpaid, Modifier.padding(bottom = 8.dp))
        sales.take(5).forEachIndexed { index, sale ->
            if (index > 0) RowDivider()
            FactRow(sale.customerName.ifEmpty { "—" }, figure(sale.amount), valueColor = if (sale.isPaid) appColors.textPrimary else appColors.owed)
        }
        if (sales.size > 5) Text("+ ${sales.size - 5} عمليات أخرى", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        SecondaryButton(
            "عرض كل العمليات (${sales.size})", Icons.AutoMirrored.Rounded.OpenInNew, { onViewTransactions(start) }, Modifier.fillMaxWidth().padding(vertical = 12.dp)
        )
    }
}
