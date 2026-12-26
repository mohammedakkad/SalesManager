package com.trader.core.domain.model

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual fun monthsBefore(from: Long, months: Int): Long =
    java.util.Calendar.getInstance().apply { timeInMillis = from; add(java.util.Calendar.MONTH, -months) }.timeInMillis
