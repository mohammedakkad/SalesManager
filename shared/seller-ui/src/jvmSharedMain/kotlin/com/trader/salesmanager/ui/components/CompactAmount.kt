package com.trader.salesmanager.ui.components

import com.trader.core.util.format.AppNumberFormat
import kotlin.math.abs

/** A chart axis amount: 500, 1.5 thousand, 2 million. One decimal only when needed, so two steps never look equal. */
fun compactAmount(value: Double): String = when {
    abs(value) >= 1_000_000 -> scaled(value / 1_000_000) + " م"
    abs(value) >= 1_000 -> scaled(value / 1_000) + " ألف"
    else -> AppNumberFormat.number(value, "%.0f")
}

private fun scaled(value: Double) = AppNumberFormat.number(value, if (value % 1.0 == 0.0) "%.0f" else "%.1f")
