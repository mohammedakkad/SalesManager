package com.trader.salesmanager.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.components.ChartPlot
import com.trader.salesmanager.ui.components.ChartSeries
import com.trader.salesmanager.ui.components.ColumnChart
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.compactAmount
import com.trader.salesmanager.ui.components.hatched
import com.trader.salesmanager.ui.inventory.invoice.formatAmount
import com.trader.salesmanager.ui.theme.appColors

internal fun figure(value: Double) = "₪${AppNumberFormat.number(value, "%,.0f")}"

/** The figure above a chart. Its mark is also the legend: the same paint that the columns have. */
private class ChartFigure(val label: String, val value: String, val color: Color? = null, val hatched: Boolean = false, val valueColor: Color? = null)

/**
 * The sales of a period, column by column: what was received and, hatched, what is still owed; below them the profit of the
 * same days with its own scale. The best one is read out until another is chosen. The same figures are there as a table.
 */
@Composable
internal fun SalesChart(title: String, bars: List<SalesBar>, height: Dp, onOpenDay: (Long) -> Unit, modifier: Modifier = Modifier) {
    val colors = appColors
    var asTable by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable(bars.firstOrNull()?.start, bars.size) { mutableStateOf<Int?>(null) }
    var pointed by remember(bars.size) { mutableStateOf<Int?>(null) }
    val best = remember(bars) { bars.indices.maxByOrNull { bars[it].total } } ?: return
    val withProfit = bars.any { it.profit != null }
    val marked = pointed ?: chosen
    val shown = bars[marked ?: best]

    Panel(modifier, title = title, trailing = {
        IconButton(onClick = { asTable = !asTable }) {
            if (asTable) Icon(Icons.Rounded.BarChart, "عرض كرسم", tint = colors.brand) else Icon(Icons.Rounded.TableRows, "عرض كجدول", tint = colors.brand)
        }
    }) {
        if (asTable) {
            SalesTable(bars.filter { it.count > 0 || (it.profit ?: 0.0) != 0.0 }, withProfit)
            return@Panel
        }
        Readout(
            if (marked == null) "الأعلى: ${shown.name}" else shown.name,
            listOfNotNull(
                ChartFigure("مدفوع", figure(shown.paid), colors.brand),
                ChartFigure("غير مدفوع", figure(shown.unpaid), colors.owed, hatched = true),
                shown.profit?.let { ChartFigure("الربح", figure(it), colors.series, valueColor = if (it < 0) colors.owed else null) },
                ChartFigure("العمليات", AppNumberFormat.number(shown.count, "%d"))
            )
        ) {
            if (shown.start != null && shown.count > 0) TextButton(onClick = { onOpenDay(shown.start) }) { Text("عمليات اليوم", color = colors.brand) }
        }
        val plots = remember(bars, colors) {
            listOfNotNull(
                ChartPlot(listOf(listOf(ChartSeries(bars.map { it.paid }, colors.brand), ChartSeries(bars.map { it.unpaid }, colors.owed, hatched = true)))),
                if (withProfit) ChartPlot(listOf(listOf(ChartSeries(bars.map { it.profit ?: 0.0 }, colors.series, below = colors.owed))), share = .4f) else null
            )
        }
        val labels = remember(bars) { bars.map { it.label } }
        ColumnChart(
            labels, plots, marked, { pointed = it }, { chosen = if (chosen == it) null else it; pointed = null }, ::compactAmount,
            "المبيعات: " + bars.joinToString("; ") {
                "${it.name}: مدفوع ${it.paid.formatAmount()}، غير مدفوع ${it.unpaid.formatAmount()}" + it.profit?.let { profit -> "، ربح ${profit.formatAmount()}" }.orEmpty()
            },
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp).height(if (withProfit) height + height * .45f else height)
        )
    }
}

/** Sales beside the profit in them, on one scale. */
@Composable
internal fun SalesProfitChart(title: String, days: List<SalesProfitDayEntry>, modifier: Modifier = Modifier) {
    val colors = appColors
    var chosen by rememberSaveable(days.firstOrNull()?.label) { mutableStateOf<Int?>(null) }
    var pointed by remember { mutableStateOf<Int?>(null) }
    val marked = (pointed ?: chosen)?.takeIf { it in days.indices }
    Panel(modifier, title = title) {
        val shown = marked?.let { days.subList(it, it + 1) } ?: days
        Readout(
            if (marked == null) "مجموع الأيام" else days[marked].label,
            listOf(
                ChartFigure("المبيعات", figure(shown.sumOf { it.sales }), colors.brand),
                shown.sumOf { it.profit }.let { ChartFigure("الربح", figure(it), colors.series, valueColor = if (it < 0) colors.owed else null) }
            )
        )
        val plots = remember(days, colors) {
            listOf(ChartPlot(listOf(listOf(ChartSeries(days.map { it.sales }, colors.brand)), listOf(ChartSeries(days.map { it.profit }, colors.series, below = colors.owed)))))
        }
        ColumnChart(
            remember(days) { days.map { it.label } }, plots, marked, { pointed = it }, { chosen = if (chosen == it) null else it; pointed = null }, ::compactAmount,
            "المبيعات والربح: " + days.joinToString("; ") { "${it.label}: مبيعات ${it.sales.formatAmount()}، ربح ${it.profit.formatAmount()}" },
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp).height(180.dp)
        )
    }
}

@Composable
private fun Readout(name: String, figures: List<ChartFigure>, action: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            action()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            figures.forEach { figure ->
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (figure.color != null) SeriesMark(figure.color, figure.hatched)
                        Text(figure.label, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        figure.value, style = MaterialTheme.typography.titleMedium, color = figure.valueColor ?: appColors.textPrimary, maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.titleMedium.fontSize)
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesMark(color: Color, hatched: Boolean) {
    val shape = RoundedCornerShape(2.dp)
    val soft = appColors.owedSoft
    Canvas(Modifier.size(10.dp).clip(shape).background(if (hatched) soft else color)) {
        if (!hatched) return@Canvas
        val step = 5.dp.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(color, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x + size.height, size.height), 1.75.dp.toPx())
            x += step
        }
    }
}

@Composable
private fun SalesTable(bars: List<SalesBar>, withProfit: Boolean) {
    @Composable
    fun Line(name: String, values: List<Pair<String, Color>>, heading: Boolean = false) {
        val style = if (heading) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, Modifier.weight(1.5f), style = style, color = if (heading) appColors.textSecondary else appColors.textPrimary)
            values.forEach { (text, color) -> Text(text, Modifier.weight(1f), style = style, color = color, textAlign = TextAlign.End, maxLines = 1) }
        }
    }
    val quiet = appColors.textSecondary
    Column(Modifier.padding(bottom = 8.dp)) {
        Line(if (withProfit) "اليوم" else "الساعة", listOfNotNull("المبيعات" to quiet, "غير مدفوع" to quiet, ("الربح" to quiet).takeIf { withProfit }), heading = true)
        bars.forEach { bar ->
            RowDivider()
            Line(
                bar.name, listOfNotNull(
                    figure(bar.total) to appColors.textPrimary,
                    figure(bar.unpaid) to if (bar.unpaid > 0) appColors.owed else quiet,
                    bar.profit?.let { figure(it) to if (it < 0) appColors.owed else appColors.textPrimary }
                )
            )
        }
    }
}

/** One amount among several: its bar shows its size beside the others. */
@Composable
internal fun MeterRow(label: String, value: String, share: Float, color: Color, detail: String = "") {
    Column(Modifier.padding(vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(appColors.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

internal fun percent(part: Double, whole: Double): String = if (whole <= 0) "" else "${AppNumberFormat.number(part / whole * 100, "%.0f")}٪"
