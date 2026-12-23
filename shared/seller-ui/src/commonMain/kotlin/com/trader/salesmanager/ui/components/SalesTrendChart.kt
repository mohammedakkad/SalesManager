package com.trader.salesmanager.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.theme.Cyan500
import com.trader.salesmanager.ui.theme.Emerald500
import com.trader.salesmanager.ui.theme.appColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** A smooth line of [values] with day [labels] below and amounts on the reading side. */
@Composable
fun SalesTrendChart(
    values: List<Double>,
    labels: List<String>,
    amountLabel: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = appColors
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.textSecondary)
    val progress = remember(values) { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(500, easing = FastOutSlowInEasing)) }
    val axis = remember(values) { chartAxis(values) }
    val axisTexts = axis.map(amountLabel) // read here, so that a new digit setting redraws the axis
    val amounts = remember(axisTexts, style, measurer) { axisTexts.map { measurer.measure(it, style, maxLines = 1) } }
    val days = remember(labels, style, measurer) { labels.map { measurer.measure(it, style, maxLines = 1) } }

    Canvas(modifier.semantics { contentDescription = description }) {
        if (values.isEmpty()) return@Canvas
        val rtl = layoutDirection == LayoutDirection.Rtl
        val gap = 6.dp.toPx()
        val amountWidth = amounts.maxOf { it.size.width } + gap
        val dayHeight = days.maxOf { it.size.height } + gap / 2
        val plotTop = amounts.first().size.height / 2f
        val plotBottom = size.height - dayHeight
        fun yOf(amount: Double) =
            plotBottom - (plotBottom - plotTop) * ((amount - axis.first()) / (axis.last() - axis.first())).toFloat()
        val zero = yOf(0.0)
        val plotStart = if (rtl) size.width - amountWidth else amountWidth
        val plotEnd = if (rtl) 0f else size.width
        val direction = if (rtl) -1 else 1

        amounts.forEachIndexed { index, text ->
            val y = yOf(axis[index])
            val base = axis[index] == 0.0
            drawLine(
                if (base) colors.border else colors.divider, Offset(plotStart, y), Offset(plotEnd, y), 1.dp.toPx(),
                pathEffect = if (base) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx())),
            )
            drawText(text, topLeft = Offset(if (rtl) plotStart + gap else plotStart - gap - text.size.width, y - text.size.height / 2f))
        }

        // Half a label of room on both sides, so the first and last day are never cut.
        val inset = days.maxOf { it.size.width } / 2f
        val width = abs(plotEnd - plotStart) - 2 * inset
        val points = values.mapIndexed { index, value ->
            val x = if (values.size == 1) width / 2 else width * index / (values.size - 1)
            Offset(plotStart + direction * (inset + x), zero + (yOf(value) - zero) * progress.value)
        }
        var freeFrom = Float.NEGATIVE_INFINITY
        points.zip(days).let { if (rtl) it.reversed() else it }.forEach { (point, text) ->
            val x = point.x - text.size.width / 2f
            if (x >= freeFrom) {
                drawText(text, topLeft = Offset(x, plotBottom + gap / 2))
                freeFrom = x + text.size.width + gap / 2
            }
        }

        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.zipWithNext { a, b ->
                val bend = (b.x - a.x) * 0.4f
                cubicTo(a.x + bend, a.y, b.x - bend, b.y, b.x, b.y)
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(points.last().x, zero)
            lineTo(points.first().x, zero)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(Emerald500.copy(alpha = 0.28f), Cyan500.copy(alpha = 0.04f)), plotTop, plotBottom))
        if (points.size == 1) drawCircle(Emerald500, 4.dp.toPx(), points.first())
        else drawPath(line, Emerald500, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Whole steps of 1, 2 or 5 times a power of ten that include zero and every value: about four up to the largest one. */
internal fun chartAxis(values: List<Double>): List<Double> {
    val max = maxOf(0.0, values.maxOrNull() ?: 0.0)
    val min = minOf(0.0, values.minOrNull() ?: 0.0)
    val rough = ((max - min) / 4).coerceAtLeast(1.0)
    val power = 10.0.pow(floor(log10(rough)))
    val step = (listOf(1.0, 2.0, 5.0).firstOrNull { it * power >= rough } ?: 10.0) * power
    val last = ceil(max / step).toInt().coerceAtLeast(1)
    return (floor(min / step).toInt()..last).map { it * step }
}
