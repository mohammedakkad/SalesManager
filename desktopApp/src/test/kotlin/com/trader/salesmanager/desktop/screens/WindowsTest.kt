package com.trader.salesmanager.desktop.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.components.PanelColumns
import com.trader.salesmanager.ui.components.SummaryAndList
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/** What the pages use to put things beside each other. */
class WindowsTest : ScreenTest() {
    private var width by mutableStateOf(600.dp)
    private fun at(text: String) = ui.onNodeWithText(text).getBoundsInRoot()

    @Test fun panelsFillAsManyColumnsAsFitAndStartAtTheTop() {
        open {
            Box(Modifier.requiredSize(width, 700.dp)) {
                PanelColumns(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    for ((name, height) in listOf("one" to 200, "two" to 100, "three" to 50)) Text(name, Modifier.fillMaxWidth().height(height.dp))
                }
            }
        }
        val top = at("one").top
        assertEquals(top, at("two").top)
        assertRightOf(ui.onNodeWithText("one"), ui.onNodeWithText("two"))
        assertEquals(at("one").left, at("three").left)
        assertEquals(at("one").bottom + 16.dp, at("three").top)
        width = 500.dp // too narrow for two
        ui.waitForIdle()
        assertEquals(listOf(top, top + 216.dp, top + 332.dp), listOf("one", "two", "three").map { at(it).top })
    }

    @Test fun theSummaryStandsStillBesideItsListAndLeadsItWhereThereIsNoRoom() {
        width = 700.dp
        open {
            Box(Modifier.requiredSize(width, 300.dp)) {
                SummaryAndList({ Text("summary") }) { items(40) { Text("row $it", Modifier.height(30.dp)) } }
            }
        }
        assertRightOf(ui.onNodeWithText("row 0"), ui.onNodeWithText("summary"))
        ui.onAllNodes(hasScrollAction())[0].performTouchInput { swipeUp() }
        ui.waitForIdle()
        ui.onNodeWithText("row 0").assertDoesNotExist()
        ui.onNodeWithText("summary").assertIsDisplayed()
        width = 400.dp
        ui.waitForIdle()
        ui.onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown() }
        ui.waitForIdle()
        assertTrue(at("summary").bottom <= at("row 0").top)
    }
}
