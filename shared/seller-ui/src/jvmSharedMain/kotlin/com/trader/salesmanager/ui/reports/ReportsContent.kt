package com.trader.salesmanager.ui.reports

import com.trader.salesmanager.ui.components.TwoPanes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.theme.appColors

/** What a report file is made for. */
enum class ReportExportAction {
    SHARE,
    PRINT
}

/**
 * First the chosen period: how much, compared with the one before, on which days, with what profit, how it was paid and by
 * whom. Then the calendar with the file of a month, and last what stands now whatever the period: debts and stock.
 * The Excel and PDF files and the printer belong to the platform.
 */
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
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        snackbarHost = messages,
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("التقارير", onNavigateUp = onNavigateUp.takeIf { showNavigateUp && !LocalWideLayout.current }) {
                if (isExporting) {
                    Box(Modifier.size(48.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = appColors.brand) }
                } else {
                    IconButton(onClick = { onExportExcel(state) }) { Icon(Icons.Rounded.TableChart, "تصدير Excel", tint = appColors.brand) }
                }
            }
        }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val sideBySide = maxWidth >= TwoPanes
            // As many columns as there is room for; one on an upright phone.
            LazyVerticalStaggeredGrid(
                StaggeredGridCells.Adaptive(308.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalItemSpacing = 16.dp, horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "period", span = StaggeredGridItemSpan.FullLine) {
                    val summary = @Composable { modifier: Modifier ->
                        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            PeriodControls(state.period, state.periodName, state.periodsBack == 0, viewModel::setPeriod, viewModel::earlierPeriod, viewModel::laterPeriod)
                            Sales(
                                state.totalAmount, state.paidAmount, state.unpaidAmount, state.txCount, state.earlier?.sales,
                                earlierName(state.period, state.periodsBack)
                            )
                        }
                    }
                    if (sideBySide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        summary(Modifier.weight(5f))
                        if (!state.isLoading) PeriodChart(state.period, state.bars, state.txCount > 0, 150.dp, onViewDayTransactions, Modifier.weight(7f))
                    } else summary(Modifier)
                }
                if (state.isLoading) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = appColors.brand) }
                    }
                    return@LazyVerticalStaggeredGrid
                }
                if (!sideBySide) item(key = "chart") { PeriodChart(state.period, state.bars, state.txCount > 0, 170.dp, onViewDayTransactions) }
                item(key = "figures") { Figures(state) }
                if (state.paymentShares.isNotEmpty()) item(key = "payments") { PaymentShares(state.paymentShares) }
                if (state.topSpenders.isNotEmpty()) {
                    item(key = "spenders") { RankPanel("أعلى 5 زبائن شراءً", state.topSpenders, state.paidAmount + state.unpaidAmount, appColors.brand) }
                }
                if (state.period == ReportPeriod.TODAY) {
                    if (state.salesProfitLast7Days.isNotEmpty()) item(key = "week") { SalesProfitChart("المبيعات مقابل الربح - آخر 7 أيام", state.salesProfitLast7Days) }
                } else if (state.hours.isNotEmpty()) {
                    item(key = "hours") { SalesChart("المبيعات حسب الساعة", state.hours, 120.dp, onViewDayTransactions) }
                }
                item(key = "month") {
                    MonthPanel(state, viewModel::selectDay, viewModel::prevMonth, viewModel::nextMonth, isExporting, exportAction, onExportPdf)
                }
                // Capture once: the lazy item lambda runs later and must not re-read live state.
                val day = state.selectedDay
                if (day != null) item(key = "day") { SelectedDay(state, day, onViewDayTransactions) }
                item(key = "parts") {
                    DayParts(if (day == null) "تحليل اليوم" else "تحليل يوم ${AppNumberFormat.number(day, "%d")}", state.todayAnalysis)
                }
                item(key = "debts") { Debts(state.debtAging) }
                if (state.topDebtors.isNotEmpty()) item(key = "debtors") { RankPanel("أعلى 5 زبائن ديناً", state.topDebtors, state.debtAging.totalAmount, appColors.owed) }
                item(key = "stock") { Stock(state) }
            }
        }
    }
}

@Composable
private fun PeriodChart(
    period: ReportPeriod, bars: List<SalesBar>, hasSales: Boolean, height: Dp, onOpenDay: (Long) -> Unit, modifier: Modifier = Modifier
) {
    val title = if (period == ReportPeriod.TODAY) "المبيعات حسب الساعة" else "المبيعات اليومية"
    if (hasSales && bars.isNotEmpty()) SalesChart(title, bars, height, onOpenDay, modifier)
    else Panel(modifier, title = title) {
        EmptyState(Icons.Rounded.BarChart, "لا مبيعات في هذه الفترة", "اختر فترة أخرى، أو ارجع بالسهم إلى فترة سابقة.")
    }
}
