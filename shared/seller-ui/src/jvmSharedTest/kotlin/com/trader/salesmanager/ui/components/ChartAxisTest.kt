package com.trader.salesmanager.ui.components

import com.trader.core.util.format.AppNumberFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ChartAxisTest {
    private val digits = AppNumberFormat.digits
    @Before fun setup() { AppNumberFormat.digits = AppNumberFormat.DigitSystem.LATIN }
    @After fun cleanup() { AppNumberFormat.digits = digits }

    private fun labels(vararg values: Double) = chartAxis(values.toList()).map(::compactAmount)

    @Test fun stepsAreRoundAndReachTheLargestValue() {
        assertEquals(listOf("0", "50", "100", "150"), labels(75.25, 0.0, 125.5))
        assertEquals(listOf("0", "500", "1 ألف", "1.5 ألف"), labels(1_100.0))
        assertEquals(listOf("0", "500 ألف", "1 م", "1.5 م"), labels(0.0, 1_100_000.0))
    }

    @Test fun anEmptyOrAllZeroWeekStillHasAnAxis() {
        assertEquals(listOf("0", "1"), labels())
        assertEquals(listOf("0", "1"), labels(0.0, 0.0))
    }

    @Test fun aNegativeDayStaysInsideTheAxis() =
        assertEquals(listOf("-100", "0", "100", "200", "300"), labels(300.0, -40.0))

    @Test fun everyMagnitudeCoversItsValuesWithDistinctLabels() {
        var max = 0.01
        while (max < 1e12) {
            for (min in listOf(0.0, -max / 3, -max * 2)) {
                val axis = chartAxis(listOf(min, max))
                assertTrue("$min..$max: $axis", axis.first() <= min && axis.last() >= max && 0.0 in axis && axis.size in 2..7)
                val texts = axis.map(::compactAmount)
                assertEquals("$min..$max: $texts", texts.size, texts.toSet().size)
            }
            max *= 1.37
        }
    }
}
