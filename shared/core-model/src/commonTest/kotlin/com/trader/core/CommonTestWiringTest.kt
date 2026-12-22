package com.trader.core

import kotlin.test.Test
import kotlin.test.assertEquals

/** Runs on both targets: proves that commonTest is executed for Android and for desktop. */
class CommonTestWiringTest {
    @Test
    fun arabicTextSurvivesCompilationOnEveryTarget() {
        assertEquals(listOf(0x0645, 0x062F, 0x064A, 0x0631), "مدير".map { it.code })
    }
}
