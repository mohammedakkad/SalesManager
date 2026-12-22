package com.trader.core.domain.model

/** Default timestamp of models and Room entities. The JVM actual is the same `System.currentTimeMillis()` call as before the move. */
expect fun currentTimeMillis(): Long
