package com.trader.core.domain.model

/** Default timestamp of the models. The JVM actual is the same `System.currentTimeMillis()` call as before the move. */
internal expect fun currentTimeMillis(): Long
