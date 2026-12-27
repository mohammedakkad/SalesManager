package com.trader.core.domain.model

/** Default timestamp of models and Room entities. The JVM actual is the same `System.currentTimeMillis()` call as before the move. */
expect fun currentTimeMillis(): Long

/** The same day and time [months] calendar months before [from], in the time zone of the device. */
expect fun monthsBefore(from: Long, months: Int): Long
