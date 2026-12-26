package com.trader.salesmanager.ui.reports

import com.trader.core.domain.model.DailySalesProfit
import com.trader.core.domain.model.Transaction
import com.trader.core.util.format.AppNumberFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The days that a report is about. The clocks change in Hebron on 28 March 2026 and back on 24 October. */
class ReportPeriodsTest {
    private val zone = TimeZone.getDefault()
    private val locale = Locale.getDefault()
    private val digits = AppNumberFormat.digits

    @Before fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Hebron"))
        Locale.setDefault(Locale.GERMANY) // a week starts on Monday
        AppNumberFormat.digits = AppNumberFormat.DigitSystem.LATIN
    }

    @After fun reset() { TimeZone.setDefault(zone); Locale.setDefault(locale); AppNumberFormat.digits = digits }

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0) =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, minute) }

    private fun text(range: Pair<Long, Long>) = listOf(range.first, range.second + 1).map { AppNumberFormat.formatDate("yyyy-MM-dd HH:mm", it) }

    @Test fun aPeriodHoldsItsFirstAndItsLastMoment() {
        val now = at(2026, 12, 16, 15, 30) // Wednesday
        assertEquals(listOf("2026-12-16 00:00", "2026-12-17 00:00"), text(periodRange(ReportPeriod.TODAY, 0, now)))
        assertEquals(listOf("2026-12-14 00:00", "2026-12-21 00:00"), text(periodRange(ReportPeriod.WEEK, 0, now)))
        assertEquals(listOf("2026-12-01 00:00", "2027-01-01 00:00"), text(periodRange(ReportPeriod.MONTH, 0, now)))
        assertEquals(listOf("2026-11-30 00:00", "2026-12-07 00:00"), text(periodRange(ReportPeriod.WEEK, 2, now)))
        assertEquals(listOf("2025-12-01 00:00", "2026-01-01 00:00"), text(periodRange(ReportPeriod.MONTH, 12, now)))
        assertEquals("the sale of midnight belongs to its day", at(2026, 12, 1).timeInMillis, periodRange(ReportPeriod.MONTH, 0, now).first)
    }

    @Test fun aRunningPeriodIsComparedWithTheSameStretchOfTheOneBefore() {
        val now = at(2026, 12, 16, 15, 30)
        assertEquals(listOf("2026-12-15 00:00", "2026-12-15 15:30"), text(earlierRange(ReportPeriod.TODAY, 0, now)).map { it })
        assertEquals(listOf("2026-12-07 00:00", "2026-12-09 15:30"), text(earlierRange(ReportPeriod.WEEK, 0, now)))
        assertEquals(listOf("2026-11-01 00:00", "2026-11-16 15:30"), text(earlierRange(ReportPeriod.MONTH, 0, now)))
        assertEquals("one that is over is compared as a whole", listOf("2026-10-01 00:00", "2026-11-01 00:00"), text(earlierRange(ReportPeriod.MONTH, 1, now)))
        assertEquals("never past its end", listOf("2026-02-01 00:00", "2026-03-01 00:00"), text(earlierRange(ReportPeriod.MONTH, 0, at(2026, 3, 31, 20))))
    }

    @Test fun everyDayHasAColumnAndItsOwnProfitAlsoWhenTheClocksChange() {
        val (start, end) = periodRange(ReportPeriod.MONTH, 0, at(2026, 3, 10))
        val sales = listOf(
            Transaction(customerId = 1, amount = 10.0, isPaid = true, date = at(2026, 3, 1).timeInMillis),
            Transaction(customerId = 1, amount = 30.0, isPaid = false, date = at(2026, 3, 30, 23, 59).timeInMillis),
            Transaction(customerId = 1, amount = 5.0, isPaid = true, date = at(2026, 3, 30, 0, 1).timeInMillis),
        )
        // The database cuts days at the offset of the start: after the change its midnight is one o'clock here.
        val offset = TimeZone.getDefault().getOffset(start).toLong()
        val day = 86_400_000L
        val profits = listOf(DailySalesProfit(start, 10.0, 4.0), DailySalesProfit((sales[1].date + offset) / day * day - offset, 35.0, -7.0))

        val bars = dayBars(ReportPeriod.MONTH, start, end, sales, profits)
        assertEquals((1..31).map { "$it" }, bars.map { it.label })
        assertEquals(listOf(SalesBar("1", "الأحد 1 مارس", 10.0, 10.0, 4.0, 1, start)), bars.take(1))
        assertEquals(listOf(35.0, 30.0, -7.0, 2), bars[29].run { listOf(total, unpaid, profit, count) })
        assertEquals(at(2026, 3, 30).timeInMillis, bars[29].start)
        assertTrue(bars.filterIndexed { index, _ -> index != 0 && index != 29 }.all { it.total == 0.0 && it.profit == 0.0 && it.count == 0 })
        assertEquals(listOf("اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة", "سبت", "أحد"),
            periodRange(ReportPeriod.WEEK, 0, at(2026, 12, 16)).let { (from, to) -> dayBars(ReportPeriod.WEEK, from, to, emptyList(), emptyList()) }.map { it.label })
    }

    @Test fun hoursCoverTheOpeningOfAShopAndEverySaleOutsideIt() {
        fun sale(hour: Int, paid: Boolean = true) = Transaction(customerId = 1, amount = 10.0, isPaid = paid, date = at(2026, 12, 1 + hour % 3, hour).timeInMillis)
        assertEquals((8..20).map { "$it" }, hourBars(listOf(sale(12))).map { it.label })
        val late = hourBars(listOf(sale(1), sale(23), sale(23, paid = false)))
        assertEquals((1..23).map { "$it" }, late.map { it.label })
        assertEquals(SalesBar("23", "من الساعة 23 إلى 0", 20.0, 10.0, count = 2), late.last())
        assertEquals(emptyList<SalesBar>(), hourBars(emptyList()))
    }

    @Test fun theNameOfAPeriodSaysItsDays() {
        val now = at(2026, 12, 16)
        fun title(period: ReportPeriod, back: Int = 0) = periodRange(period, back, now).let { (start, end) -> periodTitle(period, start, end) }
        assertEquals("الأربعاء 16 ديسمبر 2026", title(ReportPeriod.TODAY))
        assertEquals("من 14 إلى 20 ديسمبر 2026", title(ReportPeriod.WEEK))
        assertEquals("من 30 نوفمبر إلى 6 ديسمبر 2026", title(ReportPeriod.WEEK, 2))
        assertEquals("نوفمبر 2026", title(ReportPeriod.MONTH, 1))
    }
}
