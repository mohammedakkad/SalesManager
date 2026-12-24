package com.trader.salesmanager.ui.reports

import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.FactRow
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.BigAmount
import com.trader.salesmanager.ui.components.MoneySplitBar
import com.trader.salesmanager.ui.components.SegmentedChoice
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.EmptyState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.foundation.layout.ColumnScope
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.trader.salesmanager.ui.inventory.invoice.formatAmount
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.DebtAging
import com.trader.core.domain.model.Transaction
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import com.trader.salesmanager.ui.theme.appColors

/** What a report file is made for. */
enum class ReportExportAction {
    SHARE,
    PRINT
}

/** Sales, profit, stock and debt over time. The Excel and PDF files and the printer belong to the platform. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsContent(
    onNavigateUp: () -> Unit,
    onViewDayTransactions: (Long) -> Unit,
    showNavigateUp: Boolean,
    viewModel: ReportsViewModel,
    isExporting: Boolean,
    exportAction: ReportExportAction?,
    onExportExcel: (ReportsUiState) -> Unit,
    onExportPdf: (ReportExportAction) -> Unit,
    messages: @Composable () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        snackbarHost = messages,
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("التقارير", onNavigateUp = onNavigateUp.takeIf { showNavigateUp && !LocalWideLayout.current }) {
                if (isExporting) {
                    Box(Modifier.size(48.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = appColors.brand) }
                } else {
                    IconButton(onClick = { onExportExcel(uiState) }) { Icon(Icons.Rounded.TableChart, "تصدير Excel", tint = appColors.brand) }
                }
            }
        }
    ) { padding ->
        // One column on a phone; a wide window reads its panels side by side.
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Adaptive(400.dp), Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalItemSpacing = 16.dp, horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(span = StaggeredGridItemSpan.FullLine) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ReportControls(uiState.period, viewModel::setPeriod, !isExporting && uiState.isMonthlyReportReady, isExporting, exportAction, onExportPdf)
                    Sales(uiState.totalAmount, uiState.txCount, uiState.paidAmount, uiState.unpaidAmount)
                }
            }
            item { Figures(uiState) }
            if (uiState.isLoading) {
                item(span = StaggeredGridItemSpan.FullLine) {
                    Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = appColors.brand) }
                }
                return@LazyVerticalStaggeredGrid
            }
            item {
                CalendarCard(
                    month = uiState.calendarMonth, year = uiState.calendarYear, dayTotals = uiState.dayTotals, selectedDay = uiState.selectedDay,
                    onDayClick = viewModel::selectDay, onPrev = viewModel::prevMonth, onNext = viewModel::nextMonth
                )
            }
            // Capture once: the lazy item lambda runs later and must not re-read live state.
            val selectedDay = uiState.selectedDay
            if (selectedDay != null) {
                item {
                    SelectedDayDetail(
                        onViewTransactions = onViewDayTransactions, day = selectedDay, month = uiState.calendarMonth, year = uiState.calendarYear,
                        transactions = uiState.selectedDayTransactions, summary = uiState.selectedDaySummary
                    )
                }
            }
            if (uiState.salesProfitLast7Days.isNotEmpty()) {
                item {
                    ChartPanel("المبيعات مقابل الربح - آخر 7 أيام") {
                        SalesProfitBarChart(uiState.salesProfitLast7Days, Modifier.fillMaxWidth().height(190.dp))
                    }
                }
            }
            item { TodayAnalysis(uiState.todayAnalysis) }
            item { DebtAges(uiState.debtAging) }
            if (uiState.dailySales.isNotEmpty()) {
                item {
                    ChartPanel("منحنى المبيعات اليومية") { LineChart(uiState.dailySales, Modifier.fillMaxWidth().height(180.dp)) }
                }
                item {
                    ChartPanel("مدفوع مقابل غير مدفوع") {
                        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            ColorDotLabel("مدفوع", appColors.brand)
                            ColorDotLabel("غير مدفوع", appColors.owed)
                        }
                        BarChart(uiState.dailySales, Modifier.fillMaxWidth().height(160.dp))
                    }
                }
            }
            if (uiState.paymentShares.isNotEmpty()) item { PaymentShares(uiState.paymentShares) }
            if (uiState.topSpenders.isNotEmpty()) item { RankPanel("أعلى 5 زبائن شراءً", uiState.topSpenders, appColors.brand) }
            if (uiState.topDebtors.isNotEmpty()) item { RankPanel("أعلى 5 زبائن ديناً", uiState.topDebtors, appColors.owed) }
        }
    }
}

@Composable
private fun CalendarCard(
    month: Int, year: Int,
    dayTotals: Map<Int, Double>,
    selectedDay: Int?,
    onDayClick: (Int) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val arabicMonths = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )
    val maxDayTotal = dayTotals.values.maxOrNull()?.takeIf {
        it > 0
    } ?: 1.0

    val cal = Calendar.getInstance().apply {
        set(Calendar.YEAR, year); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, 1)
    }
    val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOfWeek = (cal.get(Calendar.DAY_OF_WEEK) - 1 + 7) % 7 // 0=Sun

    Panel {
        Column(Modifier.padding(vertical = 12.dp)) {
            // رأس التقويم
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrev) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "الشهر السابق")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        arabicMonths[month],
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "$year", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "الشهر التالي")
                }
            }

            Spacer(Modifier.height(8.dp))

            // أيام الأسبوع
            val weekDays = listOf("أح", "إث", "ثل", "أر", "خم", "جم", "سب")
            Row(modifier = Modifier.fillMaxWidth()) {
                weekDays.forEach { d ->
                    Text(
                        d, modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // خلايا الأيام
            val totalCells = firstDayOfWeek + daysInMonth
            val rows = (totalCells + 6) / 7
            for (row in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 0 until 7) {
                        val cellIndex = row * 7 + col
                        val day = cellIndex - firstDayOfWeek + 1
                        if (day < 1 || day > daysInMonth) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val hasData = dayTotals.containsKey(day)
                            val intensity =
                                if (hasData) (dayTotals[day]!! / maxDayTotal).toFloat() else 0f
                            val isSelected = day == selectedDay
                            val isToday = run {
                                val now = Calendar.getInstance()
                                day == now.get(Calendar.DAY_OF_MONTH) &&
                                        month == now.get(Calendar.MONTH) &&
                                        year == now.get(Calendar.YEAR)
                            }

                            CalendarDay(
                                day = day,
                                intensity = intensity,
                                hasData = hasData,
                                isSelected = isSelected,
                                isToday = isToday,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onDayClick(day)
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun CalendarDay(
    day: Int, intensity: Float, hasData: Boolean,
    isSelected: Boolean, isToday: Boolean,
    modifier: Modifier, onClick: () -> Unit
) {
    val bgColor = when {
        isSelected -> appColors.brandFill
        hasData -> appColors.brand.copy(alpha = 0.12f + intensity * 0.3f)
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> Color.White
        isToday -> appColors.brand
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "$day",
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun SelectedDayDetail(
    onViewTransactions: (Long) -> Unit = {},
    day: Int, month: Int, year: Int,
    transactions: List<Transaction>,
    summary: Triple<Double, Double, Double>
) {
    val arabicMonths = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )
    val (total, paid, unpaid) = summary

    Panel(title = "$day ${arabicMonths[month]} $year") {
        if (transactions.isEmpty()) {
            EmptyState(Icons.Rounded.EventBusy, "لا توجد عمليات في هذا اليوم", "")
            return@Panel
        }
        FactRow("الإجمالي", figure(total))
        MoneySplitBar(paid, unpaid, Modifier.padding(bottom = 8.dp))
        transactions.take(5).forEachIndexed { index, sale ->
            if (index > 0) RowDivider()
            FactRow(sale.customerName.ifEmpty { "—" }, figure(sale.amount), valueColor = if (sale.isPaid) appColors.textPrimary else appColors.owed)
        }
        if (transactions.size > 5) {
            Text("+ ${transactions.size - 5} عمليات أخرى", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        }
        SecondaryButton("عرض كل العمليات (${transactions.size})", Icons.AutoMirrored.Rounded.OpenInNew, {
            val date = Calendar.getInstance()
            date.clear()
            date.set(year, month, day)
            onViewTransactions(date.timeInMillis)
        }, Modifier.fillMaxWidth().padding(vertical = 12.dp))
    }
}

@Composable
private fun TodayAnalysis(analysis: TimeOfDayAnalysis) {
    val slots = listOf("الصباح" to analysis.morningTotal, "الظهيرة" to analysis.afternoonTotal, "المساء" to analysis.eveningTotal)
    val total = slots.sumOf { it.second }.takeIf { it > 0 } ?: 1.0
    ChartPanel("تحليل اليوم") {
        slots.forEach { (label, value) -> MeterRow(label, figure(value), (value / total).toFloat(), appColors.brand) }
    }
}

/** One amount among several: its bar shows its size beside the others. */
@Composable
private fun MeterRow(label: String, value: String, share: Float, color: Color) {
    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.titleSmall)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(appColors.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(color))
        }
    }
}

@Composable
private fun ReportControls(
    period: ReportPeriod, onPeriod: (ReportPeriod) -> Unit, canExport: Boolean, isExporting: Boolean, exportAction: ReportExportAction?,
    onExportPdf: (ReportExportAction) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SegmentedChoice(
            listOf(ReportPeriod.TODAY to "اليوم", ReportPeriod.WEEK to "الأسبوع", ReportPeriod.MONTH to "الشهر"), period, onPeriod
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                "مشاركة PDF", Icons.Rounded.Share, { onExportPdf(ReportExportAction.SHARE) }, Modifier.weight(1f), canExport,
                busy = isExporting && exportAction == ReportExportAction.SHARE
            )
            SecondaryButton(
                "طباعة", Icons.Rounded.Print, { onExportPdf(ReportExportAction.PRINT) }, Modifier.weight(1f), canExport,
                busy = isExporting && exportAction == ReportExportAction.PRINT
            )
        }
    }
}

@Composable
private fun Sales(total: Double, count: Int, paid: Double, unpaid: Double) {
    Column {
        Text("إجمالي المبيعات", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        BigAmount(total)
        if (count > 0) Text("$count عملية", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        if (paid > 0 || unpaid > 0) MoneySplitBar(paid, unpaid, Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun Figures(state: ReportsUiState) {
    val colors = appColors
    Panel {
        FactRow("صافي الربح", figure(state.netProfit), valueColor = if (state.netProfit < 0) colors.owed else colors.brand)
        RowDivider()
        FactRow("قيمة المخزون", figure(state.inventorySaleValue))
        RowDivider()
        FactRow("تكلفة المخزون", figure(state.inventoryCostValue))
        RowDivider()
        FactRow("ديون متأخرة", figure(state.debtAging.totalAmount), valueColor = if (state.debtAging.totalAmount > 0) colors.owed else colors.textPrimary)
    }
}

private fun figure(value: Double) = "₪${AppNumberFormat.number(value, "%,.0f")}"

@Composable
private fun DebtAges(debts: DebtAging) {
    val rows = listOf(
        Triple("أقل من أسبوع", debts.lessThanWeekAmount, debts.lessThanWeekCount),
        Triple("أسبوع إلى شهر", debts.oneWeekToOneMonthAmount, debts.oneWeekToOneMonthCount),
        Triple("شهر إلى 3 أشهر", debts.oneMonthToThreeMonthsAmount, debts.oneMonthToThreeMonthsCount),
        Triple("أكثر من 3 أشهر", debts.moreThanThreeMonthsAmount, debts.moreThanThreeMonthsCount)
    )
    val most = rows.maxOf { it.second }.takeIf { it > 0 } ?: 1.0
    ChartPanel("تحليل أعمار الديون") {
        rows.forEach { (label, amount, count) -> MeterRow("$label ($count)", figure(amount), (amount / most).toFloat(), appColors.owed) }
    }
}

@Composable
private fun ChartPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Panel(title = title) { Column(Modifier.padding(vertical = 12.dp), content = content) }
}

/** The first day stands where reading starts, above its own label: a canvas does not turn around by itself. */
@Composable
private fun Modifier.fromTheStart(): Modifier = if (LocalLayoutDirection.current == LayoutDirection.Rtl) scale(-1f, 1f) else this

@Composable
private fun LineChart(data: List<DaySalesEntry>, modifier: Modifier) {

    val colors = appColors
    Canvas(modifier = modifier.fromTheStart().semantics {
        contentDescription = "المبيعات اليومية: " + data.joinToString("; ") { "${it.label}: ${it.total.formatAmount()}" }
    }) {
        if (data.isEmpty()) return@Canvas

        val maxVal = data.maxOf { it.total }.takeIf { it > 0 } ?: 1.0
        val stepX = size.width / (data.size - 1).coerceAtLeast(1)
        val points = data.mapIndexed { i, e ->
            Offset(i * stepX, size.height * (1f - (e.total / maxVal).toFloat()))
        }
        val visible = points
            .take((points.size).toInt().coerceAtLeast(1).coerceAtMost(points.size))

        if (visible.size < 2) {
            visible.firstOrNull()?.let { drawCircle(colors.brand, 5.dp.toPx(), it) }
            return@Canvas
        }

        // Build a smooth Bezier path through all visible points.
        // Control points are derived by offsetting 40 % of the horizontal distance
        // which gives a fluid S-curve feel without overshooting vertically.
        val linePath = Path().apply {
            moveTo(visible.first().x, visible.first().y)
            for (i in 0 until visible.size - 1) {
                val p0 = visible[i]
                val p1 = visible[i + 1]
                val cp1x = p0.x + (p1.x - p0.x) * 0.4f
                val cp2x = p0.x + (p1.x - p0.x) * 0.6f
                cubicTo(cp1x, p0.y, cp2x, p1.y, p1.x, p1.y)
            }
        }

        // Closed fill path uses the same Bezier line, then drops straight down.
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(visible.last().x, size.height)
            lineTo(visible.first().x, size.height)
            close()
        }

        drawPath(fillPath, colors.brand.copy(alpha = .12f))
        // Smooth Bezier stroke
        drawPath(linePath, colors.brand, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))

        // Data-point dots
        visible.forEach { pt ->
            drawCircle(colors.cardBackground, 5.dp.toPx(), pt)
            drawCircle(colors.brand, 3.dp.toPx(), pt)
        }
    }
}

@Composable
private fun BarChart(data: List<DaySalesEntry>, modifier: Modifier) {

    val colors = appColors
    Canvas(modifier = modifier.fromTheStart().semantics {
        contentDescription = "المدفوع وغير المدفوع: " + data.joinToString("; ") { "${it.label}: مدفوع ${it.paid.formatAmount()}، غير مدفوع ${(it.total - it.paid).formatAmount()}" }
    }) {
        if (data.isEmpty()) return@Canvas

        val maxVal = data.maxOf { it.total }.takeIf { it > 0 } ?: 1.0
        val groupW = size.width / data.size
        val barW = (groupW * 0.35f).coerceAtMost(28.dp.toPx())
        val r = 6.dp.toPx()

        data.forEachIndexed { i, entry ->
            val left = i * groupW + groupW / 2 - barW - 1.dp.toPx()
            val paidH = (entry.paid / maxVal * size.height).toFloat().coerceAtLeast(0f)
            val unpaidH = ((entry.total - entry.paid) / maxVal * size.height)
                .toFloat().coerceAtLeast(0f)

            // Paid bar — top-only rounded corners for a modern card-bar look
            drawTopRoundedBar(
                color = colors.brand,
                left = left,
                barWidth = barW,
                barHeight = paidH,
                bottomY = size.height,
                cornerRadius = r
            )

            // Unpaid bar
            drawTopRoundedBar(
                color = colors.owed.copy(alpha = 0.75f),
                left = left + barW + 2.dp.toPx(),
                barWidth = barW,
                barHeight = unpaidH,
                bottomY = size.height,
                cornerRadius = r
            )
        }
    }
}

/**
 * Draws a rectangle with rounded corners only on the top-left and top-right,
 * giving bars the modern "card pillar" appearance without extra dependencies.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTopRoundedBar(
    color: Color,
    left: Float,
    barWidth: Float,
    barHeight: Float,
    bottomY: Float,
    cornerRadius: Float
) {
    if (barHeight <= 0f) return
    val top = bottomY - barHeight
    val right = left + barWidth
    val r = cornerRadius.coerceAtMost(barWidth / 2f).coerceAtMost(barHeight / 2f)

    val path = Path().apply {
        moveTo(left, bottomY)
        lineTo(left, top + r)
        arcTo(Rect(left, top, left + r * 2f, top + r * 2f), 180f, 90f, false)
        lineTo(right - r, top)
        arcTo(Rect(right - r * 2f, top, right, top + r * 2f), 270f, 90f, false)
        lineTo(right, bottomY)
        close()
    }
    drawPath(path, color)
}

@Composable
private fun SalesProfitBarChart(data: List<SalesProfitDayEntry>, modifier: Modifier) {
    val colors = appColors

    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
    val axisColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ColorDotLabel("المبيعات", appColors.brand)
            ColorDotLabel("الربح", appColors.series)
        }

        Canvas(modifier = modifier.fromTheStart().semantics {
            contentDescription = "المبيعات والربح: " + data.joinToString("; ") {
                "${it.label}: مبيعات ${it.sales.formatAmount()}، ربح ${it.profit.formatAmount()}"
            }
        }) {
            if (data.isEmpty()) return@Canvas

            val cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            val h = size.height
            val w = size.width

            val maxUp = max(
                data.maxOf { it.sales },
                data.maxOf { max(0.0, it.profit) }
            ).coerceAtLeast(1.0)
            val minProfit = data.minOf { it.profit }
            val maxDown = if (minProfit < 0) -minProfit else 0.0
            val totalMag = maxUp + maxDown

            val yZero = when {
                maxDown <= 1e-9 -> h
                maxUp <= 1e-9 -> 0f
                else -> (h * (maxUp / totalMag)).toFloat()
            }

            val posSpan = yZero
            val negSpan = h - yZero
            val safeMaxDown = maxDown.coerceAtLeast(1e-9)

            // Horizontal grid (reference lines), evenly spaced
            repeat(4) { i ->
                val y = h * (i + 1) / 5f
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Zero / baseline
            drawLine(
                color = axisColor,
                start = Offset(0f, yZero),
                end = Offset(w, yZero),
                strokeWidth = 1.dp.toPx()
            )

            val groupWidth = w / data.size
            val gap = 4.dp.toPx()
            val pairPadding = groupWidth * 0.06f

            data.forEachIndexed { index, entry ->
                val inner = groupWidth - 2f * pairPadding
                val barW = max((inner - gap) / 2f, 2.dp.toPx()).coerceAtMost(28.dp.toPx())
                val pairWidth = barW * 2f + gap
                val groupLeft = index * groupWidth
                val startX = groupLeft + (groupWidth - pairWidth) / 2f
                val salesLeft = startX
                val profitLeft = startX + barW + gap

                val salesH = (entry.sales / maxUp * posSpan).toFloat().coerceAtLeast(0f)
                drawRoundRect(
                    color = colors.brand,
                    topLeft = Offset(salesLeft, yZero - salesH),
                    size = Size(barW, salesH),
                    cornerRadius = cornerRadius
                )

                if (entry.profit >= 0) {
                    val profitH =
                        (entry.profit / maxUp * posSpan).toFloat().coerceAtLeast(0f)
                    drawRoundRect(
                        color = colors.series,
                        topLeft = Offset(profitLeft, yZero - profitH),
                        size = Size(barW, profitH),
                        cornerRadius = cornerRadius
                    )
                } else {
                    val profitH =
                        (-entry.profit / safeMaxDown * negSpan).toFloat().coerceAtLeast(0f)
                    drawRoundRect(
                        color = colors.owed,
                        topLeft = Offset(profitLeft, yZero),
                        size = Size(barW, profitH),
                        cornerRadius = cornerRadius
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            data.forEach { entry ->
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorDotLabel(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DonutChart(data: List<PaymentShare>, modifier: Modifier) {
    val donutColors = shareColors()
    val total = data.sumOf {
        it.amount
    }.takeIf {
        it > 0
    } ?: 1.0
    Canvas(modifier = modifier.semantics {
        contentDescription = "طرق الدفع: " + data.joinToString("; ") { "${it.name}: ${it.amount.formatAmount()}" }
    }) {
        val stroke = 28.dp.toPx()
        val radius = min(size.width, size.height) / 2f - stroke / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        var startAngle = -90f
        data.forEachIndexed { i, share ->
            val sweep = (share.amount / total * 360).toFloat()
            drawArc(
                donutColors[i % donutColors.size], startAngle, sweep, false,
                Offset(center.x - radius, center.y - radius),
                Size(radius * 2, radius * 2), style = Stroke(stroke)
            )
            startAngle += sweep
        }
    }
}

/** The parts of the ring, in the order of the legend. Red stays out: it means debt everywhere else. */
@Composable
private fun shareColors() = listOf(appColors.brand, appColors.series, appColors.warning, appColors.textSecondary, appColors.textSubtle)

@Composable
private fun PaymentShares(shares: List<PaymentShare>) {
    val colors = shareColors()
    val total = shares.sumOf { it.amount }.takeIf { it > 0 } ?: 1.0
    ChartPanel("توزيع طرق الدفع") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DonutChart(shares, Modifier.size(140.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shares.forEachIndexed { index, share ->
                    ColorDotLabel("${share.name} (${(share.amount / total * 100).toInt()}%)", colors[index % colors.size])
                }
            }
        }
    }
}

@Composable
private fun RankPanel(title: String, customers: List<CustomerRank>, color: Color) {
    val most = customers.maxOf { it.amount }.takeIf { it > 0 } ?: 1.0
    ChartPanel(title) { customers.forEach { MeterRow(it.name, figure(it.amount), (it.amount / most).toFloat(), color) } }
}
