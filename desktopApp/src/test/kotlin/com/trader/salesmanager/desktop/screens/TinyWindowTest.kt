package com.trader.salesmanager.desktop.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.components.MoneySplitBar
import com.trader.salesmanager.ui.components.PanelColumns
import org.junit.Test

/** The parts that measure themselves. A window has almost no size for a moment while a phone is turned. */
class TinyWindowTest : ScreenTest() {
    @Test fun theBarOfPaidAndUnpaidTakesAnyWidth() {
        var width by mutableStateOf(0)
        open { Box(Modifier.requiredWidth(width.dp)) { MoneySplitBar(900.0, 350.5) } }
        for (next in (0..20) + listOf(60, 119, 235, 360)) { width = next; ui.waitForIdle() }
        ui.onNodeWithText("900.00").assertIsDisplayed()
        ui.onNodeWithText("350.50").assertIsDisplayed()
    }

    @Test fun thePanelsBesideEachOtherTakeAnyWidth() {
        var width by mutableStateOf(0)
        open { Box(Modifier.requiredWidth(width.dp)) { PanelColumns { MoneySplitBar(1.0, 2.0); MoneySplitBar(3.0, 4.0) } } }
        for (next in (0..20) + listOf(300, 640, 900)) { width = next; ui.waitForIdle() }
        ui.onNodeWithText("4.00").assertIsDisplayed()
    }
}
