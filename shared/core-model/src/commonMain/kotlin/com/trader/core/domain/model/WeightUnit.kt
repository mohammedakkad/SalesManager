package com.trader.core.domain.model

/** وحدات الوزن — الكميات تُخزّن دائماً بالكيلو ثم تُحوَّل للعرض */
enum class WeightUnit(val label: String, val kgFactor: Double) {
    KG ("كيلو", 1.0),
    OZ ("أوقية", 0.250),
    GRAM("غرام", 0.001) // 1 غرام = 0.001 كيلو
}
