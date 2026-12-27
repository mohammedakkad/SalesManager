package com.trader.salesmanager.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.theme.appColors

/** One value for each place of the axis, up from the base line or, when negative, down from it in [below]. Hatching is money not received yet. */
class ChartSeries(val values: List<Double>, val color: Color, val below: Color = color, val hatched: Boolean = false)

/** A measure with a scale of its own. Its [groups] stand side by side; the series of one group stand on each other. [share] is of the height. */
class ChartPlot(val groups: List<List<ChartSeries>>, val share: Float = 1f)

/**
 * Columns over one axis of [labels], with amounts on the reading side. Several plots stand below each other over the same
 * days. A tap, a finger drawn across or a mouse over a column answers with its place; [marked] shows which one is read.
 */
@Composable
fun ColumnChart(
    labels: List<String>,
    plots: List<ChartPlot>,
    marked: Int?,
    onPoint: (Int?) -> Unit,
    onSelect: (Int) -> Unit,
    amountLabel: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = appColors
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.textSecondary)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val axes = remember(plots) { plots.map { chartAxis(it.heights(labels.size), if (it.share < .5f) 2 else 4) } }
    val axisTexts = axes.map { it.map(amountLabel) } // read here, so that a new digit setting redraws the axis
    val amounts = remember(axisTexts, style, measurer) { axisTexts.map { axis -> axis.map { measurer.measure(it, style, maxLines = 1) } } }
    val names = remember(labels, style, measurer) { labels.map { measurer.measure(it, style, maxLines = 1) } }
    val gap = with(LocalDensity.current) { 6.dp.toPx() }
    val margin = amounts.maxOf { axis -> axis.maxOf { it.size.width } } + gap

    fun placeAt(x: Float, width: Float): Int? {
        val along = if (rtl) width - margin - x else x - margin
        return if (labels.isEmpty() || along < 0) null else (along / ((width - margin) / labels.size)).toInt().takeIf { it < labels.size }
    }
    val point by rememberUpdatedState(onPoint)
    val select by rememberUpdatedState(onSelect)

    Canvas(
        modifier.semantics { contentDescription = description }
            .pointerInput(labels.size, margin, rtl) { detectTapGestures { at -> placeAt(at.x, size.width.toFloat())?.let { select(it) } } }
            .pointerInput(labels.size, margin, rtl) {
                detectHorizontalDragGestures(onDragEnd = { }) { change, _ -> placeAt(change.position.x, size.width.toFloat())?.let { point(it) } }
            }
            .pointerInput(labels.size, margin, rtl) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val mouse = event.changes.firstOrNull { it.type == PointerType.Mouse } ?: continue
                        when (event.type) {
                            PointerEventType.Move, PointerEventType.Enter -> point(placeAt(mouse.position.x, size.width.toFloat()))
                            PointerEventType.Exit -> point(null)
                        }
                    }
                }
            }
    ) {
        if (labels.isEmpty()) return@Canvas
        val direction = if (rtl) -1 else 1
        val plotStart = if (rtl) size.width - margin else margin
        val plotEnd = if (rtl) 0f else size.width
        val slot = (size.width - margin) / labels.size
        fun centre(index: Int) = plotStart + direction * slot * (index + .5f)

        val nameHeight = names.maxOf { it.size.height } + gap / 2
        val textHeight = amounts.first().first().size.height.toFloat()
        val between = textHeight + gap
        val room = size.height - nameHeight - between * (plots.size - 1) - textHeight / 2
        val shares = plots.sumOf { it.share.toDouble() }.toFloat()

        marked?.takeIf { it in labels.indices }?.let {
            drawRoundRect(
                colors.surfaceVariant, Offset(centre(it) - slot / 2, 0f), Size(slot, size.height - nameHeight), CornerRadius(4.dp.toPx())
            )
        }

        var top = textHeight / 2
        plots.forEachIndexed { index, plot ->
            val axis = axes[index]
            val height = room * plot.share / shares
            val bottom = top + height
            fun yOf(amount: Double) = bottom - height * ((amount - axis.first()) / (axis.last() - axis.first())).toFloat()
            axis.forEachIndexed { line, amount ->
                val y = yOf(amount)
                drawLine(if (amount == 0.0) colors.border else colors.divider, Offset(plotStart, y), Offset(plotEnd, y), 1.dp.toPx())
                val text = amounts[index][line]
                drawText(text, topLeft = Offset(if (rtl) plotStart + gap else plotStart - gap - text.size.width, y - text.size.height / 2f))
            }
            val space = 2.dp.toPx()
            val thickness = ((slot * .72f - space * (plot.groups.size - 1)) / plot.groups.size).coerceIn(1.dp.toPx(), 24.dp.toPx())
            for (place in labels.indices) plot.groups.forEachIndexed { group, series ->
                val x = centre(place) + direction * (group - (plot.groups.size - 1) / 2f) * (thickness + space)
                drawStack(series, place, x - thickness / 2, thickness, yOf(0.0), space, ::yOf, colors.owedSoft)
            }
            top = bottom + between
        }

        // The same distance between all names, wide enough for the longest one.
        val widest = names.maxOf { it.size.width } + gap
        val step = STEPS.firstOrNull { it * slot >= widest } ?: labels.size
        for (place in labels.indices step step) {
            val text = names[place]
            val x = (centre(place) - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
            drawText(text, topLeft = Offset(x, size.height - text.size.height))
        }
    }
}

private val STEPS = listOf(1, 2, 3, 4, 5, 6, 7, 10, 15)

/** The height of every stack, and how far each goes below the base line. */
private fun ChartPlot.heights(count: Int): List<Double> = groups.flatMap { group ->
    (0 until count).flatMap { place ->
        val values = group.map { it.values.getOrElse(place) { 0.0 } }
        listOf(values.filter { it > 0 }.sum(), values.filter { it < 0 }.sum())
    }
}

private fun DrawScope.drawStack(
    series: List<ChartSeries>, place: Int, left: Float, thickness: Float, base: Float, space: Float, yOf: (Double) -> Float, soft: Color
) {
    val parts = series.map { it to it.values.getOrElse(place) { 0.0 } }.filter { it.second != 0.0 }
    var reached = 0.0
    var from = base
    parts.filter { it.second > 0 }.let { up ->
        up.forEachIndexed { index, (part, value) ->
            reached += value
            // Something small is still something: it stays visible.
            val to = minOf(yOf(reached), from - 2.dp.toPx())
            drawPart(part, part.color, Rect(left, to, left + thickness, from), index == up.lastIndex, soft)
            from = to - space
        }
    }
    parts.filter { it.second < 0 }.forEach { (part, value) ->
        drawPart(part, part.below, Rect(left, base, left + thickness, maxOf(yOf(value), base + 2.dp.toPx())), true, soft, down = true)
    }
}

/** Square at the base line, rounded where the value ends. */
private fun DrawScope.drawPart(part: ChartSeries, color: Color, area: Rect, ends: Boolean, soft: Color, down: Boolean = false) {
    if (area.height <= 0) return
    val round = if (ends) CornerRadius(minOf(4.dp.toPx(), area.width / 2, area.height)) else CornerRadius.Zero
    val none = CornerRadius.Zero
    val shape = Path().apply {
        addRoundRect(if (down) RoundRect(area, none, none, round, round) else RoundRect(area, round, round, none, none))
    }
    if (!part.hatched) {
        drawPath(shape, color)
        return
    }
    drawPath(shape, soft)
    clipPath(shape) {
        val step = 5.dp.toPx()
        var x = area.left - area.height
        while (x < area.right) {
            drawLine(color, Offset(x, area.top), Offset(x + area.height, area.bottom), 1.75.dp.toPx())
            x += step
        }
    }
}
