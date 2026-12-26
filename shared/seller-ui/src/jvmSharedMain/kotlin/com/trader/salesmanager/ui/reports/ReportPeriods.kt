package com.trader.salesmanager.ui.reports

import com.trader.core.domain.model.DailySalesProfit
import com.trader.core.domain.model.Transaction
import com.trader.core.util.format.AppNumberFormat
import java.util.Calendar

/**
 * One column of the chart of a period: a day, or an hour of a single day. [profit] is only known by day; [start] opens
 * the sales of the day. [label] stands below the column and [name] says in full what it is.
 */
data class SalesBar(
    val label: String, val name: String, val total: Double, val paid: Double, val profit: Double? = null, val count: Int = 0, val start: Long? = null
) {
    val unpaid: Double get() = total - paid
}

/** What the same stretch of the period before it brought. */
data class EarlierPeriod(val sales: Double, val profit: Double)

/** From the first to the last millisecond of a period; [back] is how many periods ago it was. */
internal fun periodRange(period: ReportPeriod, back: Int = 0, now: Calendar = Calendar.getInstance()): Pair<Long, Long> {
    val day = (now.clone() as Calendar).atMidnight()
    when (period) {
        ReportPeriod.TODAY -> day.add(Calendar.DAY_OF_MONTH, -back)
        ReportPeriod.WEEK -> {
            while (day.get(Calendar.DAY_OF_WEEK) != day.firstDayOfWeek) day.add(Calendar.DAY_OF_MONTH, -1)
            day.add(Calendar.DAY_OF_MONTH, -7 * back)
        }
        ReportPeriod.MONTH -> { day.set(Calendar.DAY_OF_MONTH, 1); day.add(Calendar.MONTH, -back) }
    }
    val start = day.timeInMillis
    when (period) {
        ReportPeriod.TODAY -> day.add(Calendar.DAY_OF_MONTH, 1)
        ReportPeriod.WEEK -> day.add(Calendar.DAY_OF_MONTH, 7)
        ReportPeriod.MONTH -> day.add(Calendar.MONTH, 1)
    }
    return start to day.timeInMillis - 1
}

/** The period before it. A running period is compared with as much of the earlier one as has passed of itself. */
internal fun earlierRange(period: ReportPeriod, back: Int = 0, now: Calendar = Calendar.getInstance()): Pair<Long, Long> {
    val (start, end) = periodRange(period, back + 1, now)
    return if (back > 0) start to end else start to minOf(end, start + (now.timeInMillis - periodRange(period, 0, now).first))
}

private fun Calendar.atMidnight() = apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}

/** The day that a moment of it belongs to, the same number for every moment of the day. */
private fun Calendar.dayNumber(moment: Long): Int { timeInMillis = moment; return get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }

/** Rows of the database by day. Their days start at midnight of one offset, so when the clocks change one can start an hour off. */
internal fun List<DailySalesProfit>.byDay(): Map<Int, DailySalesProfit> {
    val calendar = Calendar.getInstance()
    return associateBy { calendar.dayNumber(it.dayStartMillis + HALF_A_DAY) }
}

internal fun Map<Int, DailySalesProfit>.of(dayStart: Long): DailySalesProfit? = this[Calendar.getInstance().dayNumber(dayStart + HALF_A_DAY)]

private const val HALF_A_DAY = 12 * 60 * 60 * 1000L

/** Every day from [start] to [end], also those without sales: a gap in the sales is a gap in the chart. */
internal fun dayBars(period: ReportPeriod, start: Long, end: Long, sales: List<Transaction>, profits: List<DailySalesProfit>): List<SalesBar> {
    val calendar = Calendar.getInstance()
    val byDay = sales.groupBy { calendar.dayNumber(it.date) }
    val profit = profits.byDay()
    val day = Calendar.getInstance().apply { timeInMillis = start }
    return buildList {
        while (day.timeInMillis <= end) {
            val at = day.timeInMillis
            val label = if (period == ReportPeriod.WEEK) AppNumberFormat.formatDate("EEEE", at).removePrefix("ال") else AppNumberFormat.number(day.get(Calendar.DAY_OF_MONTH), "%d")
            add(bar(label, AppNumberFormat.formatDate("EEEE d MMMM", at), byDay[calendar.dayNumber(at)].orEmpty(), profit.of(at)?.profit ?: 0.0, at))
            day.add(Calendar.DAY_OF_MONTH, 1)
        }
    }
}

/** The sales of all days by the hour they were made in. Hours before the first and after the last sale are shown only from 8 to 20. */
internal fun hourBars(sales: List<Transaction>): List<SalesBar> {
    if (sales.isEmpty()) return emptyList()
    val calendar = Calendar.getInstance()
    val byHour = sales.groupBy { calendar.timeInMillis = it.date; calendar.get(Calendar.HOUR_OF_DAY) }
    return (minOf(8, byHour.keys.min())..maxOf(20, byHour.keys.max())).map { hour ->
        fun text(value: Int) = AppNumberFormat.number(value % 24, "%d")
        bar(text(hour), "من الساعة ${text(hour)} إلى ${text(hour + 1)}", byHour[hour].orEmpty())
    }
}

private fun bar(label: String, name: String, sales: List<Transaction>, profit: Double? = null, start: Long? = null) =
    SalesBar(label, name, sales.sumOf { it.amount }, sales.filter { it.isPaid }.sumOf { it.amount }, profit, sales.size, start)
