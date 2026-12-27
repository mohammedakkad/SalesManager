package com.trader.core

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals

/** Runs on both targets: proves that the jvmShared level can use `java.*` on Android and on desktop. */
class JvmSharedTestWiringTest {
    @Test
    fun javaTypesAreAvailableOnBothTargets() {
        assertEquals("0.30", (BigDecimal("0.10") + BigDecimal("0.20")).toPlainString())
    }
}
