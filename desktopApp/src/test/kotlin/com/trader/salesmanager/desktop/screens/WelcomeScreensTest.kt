package com.trader.salesmanager.desktop.screens

import com.trader.salesmanager.ui.start.LocalDarkTop
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.navigation.SplashCheckScreen
import com.trader.salesmanager.ui.start.WelcomeScreen
import kotlin.test.Test
import kotlin.test.assertEquals

class WelcomeScreensTest : ScreenTest() {
    @Composable private fun Phone(content: @Composable () -> Unit) = Box(Modifier.requiredSize(360.dp, 740.dp)) { content() }

    @Test fun theSplashEndsItsMovementOnceAndKeepsWaiting() {
        var ends = 0
        ui.mainClock.autoAdvance = false
        open { SplashCheckScreen(onIntroEnd = { ends++ }) }
        for (at in listOf(200, 450, 700)) { ui.mainClock.advanceTimeBy(250); picture("splash-$at") }
        assertEquals(0, ends)
        ui.mainClock.advanceTimeBy(600)
        assertEquals(1, ends)
        ui.mainClock.advanceTimeBy(5000)
        assertEquals(1, ends)
        ui.onNodeWithText("جاري التحقق من الحساب...").assertIsDisplayed()
        picture("splash-waiting")
    }

    @Test fun aKnownAccountSeesTheNameWithoutTheCheck() {
        open { SplashCheckScreen(introDone = true, checking = false) }
        ui.onNodeWithText("مدير المبيعات").assertIsDisplayed()
        ui.onNodeWithText("جاري التحقق من الحساب...").assertDoesNotExist()
        picture("splash-known")
    }

    @Test fun theWelcomePagesFollowEachOtherAndEndWithStart() {
        var done = 0
        ui.mainClock.autoAdvance = false
        open { Phone { WelcomeScreen { done++ } } }
        for ((page, title) in listOf("سجّل البيع كما يحدث", "اعرف من عليه مال", "اعمل حتى بلا إنترنت").withIndex()) {
            ui.mainClock.advanceTimeBy(1500)
            picture("welcome-${page + 1}-playing")
            ui.mainClock.advanceTimeBy(2500)
            ui.onNodeWithText(title).assertIsDisplayed()
            ui.onNodeWithContentDescription("صفحة ${page + 1} من 3").assertExists()
            picture("welcome-${page + 1}")
            assertEquals(0, done)
            ui.onNodeWithText(if (page < 2) "التالي" else "ابدأ").performClick()
        }
        ui.mainClock.advanceTimeByFrame()
        assertEquals(1, done)
    }

    @Test fun aPhoneHeldSidewaysShowsThePictureBesideTheText() {
        ui.mainClock.autoAdvance = false
        open { Box(Modifier.requiredSize(640.dp, 336.dp)) { WelcomeScreen { } } }
        ui.mainClock.advanceTimeBy(4_000)
        ui.onNodeWithText("سجّل البيع كما يحدث").assertIsDisplayed()
        ui.onNodeWithText("التالي").assertIsDisplayed()
        ui.onNodeWithText("تخطّي").assertIsDisplayed()
        picture("welcome-sideways")
    }

    @Test fun theWelcomePagesCanBeSkippedAtOnce() {
        var done by mutableStateOf(0)
        open { WelcomeScreen { done++ } }
        picture("welcome-wide")
        ui.onNodeWithText("تخطّي").performClick()
        assertEquals(1, done)
    }

    @Test fun theHostLearnsWhenAPageIsDarkUnderTheStatusBar() {
        val dark = mutableIntStateOf(0)
        var page by mutableStateOf(0)
        open {
            CompositionLocalProvider(LocalDarkTop provides dark) {
                when (page) {
                    0 -> SplashCheckScreen()
                    1 -> WelcomeScreen {}
                    else -> Text("الرئيسية")
                }
            }
        }
        assertEquals(1, dark.intValue)
        for ((next, count) in listOf(1 to 1, 2 to 0)) {
            ui.runOnIdle { page = next }
            ui.waitForIdle()
            assertEquals(count, dark.intValue)
        }
    }
}
