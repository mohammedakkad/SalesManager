package com.trader.core.domain.model

import com.trader.core.util.format.AppNumberFormat

/** يحوّل الكمية المخزنة (بالكيلو دائماً) إلى وحدة العرض */
fun ProductUnit.displayQuantity(rawKg: Double): String = when {
    unitType != UnitType.WEIGHT -> AppNumberFormat.number(rawKg.toInt(), "%d")
    else -> {
        val displayValue = rawKg / weightUnit.kgFactor
        if (displayValue == displayValue.toLong().toDouble())
            AppNumberFormat.number(displayValue.toLong(), "%d")
        else
            AppNumberFormat.number(displayValue, "%.1f")
    }
}
