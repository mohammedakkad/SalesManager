package com.trader.salesmanager.sales

import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeUsage
import java.util.Calendar

/** The day of this moment as the register writes it, "2026-12-26". It sorts like the days themselves. */
fun Calendar.dayKey(): String =
    "${get(Calendar.YEAR)}-${(get(Calendar.MONTH) + 1).toString().padStart(2, '0')}-${get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')}"

/** The start of the running [period], with the same first day of the week as the reports. */
internal fun Calendar.startOf(period: FreePeriod): Calendar = midnight().apply {
    when (period) {
        FreePeriod.DAY -> Unit
        FreePeriod.WEEK -> while (get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) add(Calendar.DAY_OF_MONTH, -1)
        FreePeriod.MONTH -> set(Calendar.DAY_OF_MONTH, 1)
    }
}

fun Calendar.midnight(): Calendar = (clone() as Calendar).apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}

/** The sales of these days that count in the periods running at [now]. */
fun Map<String, Int>.usageAt(now: Calendar): FreeUsage {
    fun since(period: FreePeriod): Int { val first = now.startOf(period).dayKey(); return entries.sumOf { (day, count) -> if (day >= first) count else 0 } }
    return FreeUsage(since(FreePeriod.DAY), since(FreePeriod.WEEK), since(FreePeriod.MONTH))
}
