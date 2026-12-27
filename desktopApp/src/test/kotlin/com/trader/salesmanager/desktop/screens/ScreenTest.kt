package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.isRoot
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.width
import com.trader.core.domain.repository.ThemeSettings
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.theme.SalesManagerTheme
import java.io.File
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.setMain
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource

/** Opens a shared screen on the desktop, in the app's theme and with Western digits. */
abstract class ScreenTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var digits: AppNumberFormat.DigitSystem

    // A window delivers clicks on the main thread, the test rule on the test's own: let both count as the main thread.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val main = UnconfinedTestDispatcher()

    // The outermost rule: what a test opened is closed first. The next test brings its own main thread, and until then this one
    // stays: the window's own takes a while to be created, and an event of Firebase that arrived meanwhile stopped its database
    // for all tests after it.
    @OptIn(ExperimentalCoroutinesApi::class)
    @get:Rule(order = -10) val mainThread = object : ExternalResource() {
        override fun before() = Dispatchers.setMain(main)
    }

    @Before fun prepareScreen() {
        digits = AppNumberFormat.digits
        AppNumberFormat.digits = AppNumberFormat.DigitSystem.LATIN
    }

    @After fun restore() { AppNumberFormat.digits = digits }

    protected fun open(screen: @Composable () -> Unit) {
        ui.setContent { SalesManagerTheme(LightTheme) { screen() } }
        ui.waitForIdle()
    }

    /** Ends the short waits of a view model, such as the pause after typing in a search field. */
    @OptIn(ExperimentalCoroutinesApi::class)
    protected fun passTime(millis: Long) {
        ui.runOnIdle { main.scheduler.advanceTimeBy(millis) }
        ui.waitForIdle()
    }

    /** Kept as a build report, so that the Windows rendering can be checked by eye in CI. */
    protected fun picture(name: String) {
        val bitmap = ui.onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap() // a form over the page is a root of its own
        val png = checkNotNull(Image.makeFromBitmap(bitmap).encodeToData()).bytes
        File("build/reports/screenshots").apply { mkdirs() }.resolve("$name.png").writeBytes(png)
    }

    /** Right-to-left: [first] is further right than [second]. */
    protected fun assertRightOf(first: SemanticsNodeInteraction, second: SemanticsNodeInteraction) {
        val a = first.getBoundsInRoot(); val b = second.getBoundsInRoot()
        assertTrue(a.width.value > 0 && b.width.value > 0, "not drawn: $a, $b")
        assertTrue(a.left >= b.right, "not right-to-left: $a, $b")
    }

    private object LightTheme : ThemeSettings {
        override val darkMode = MutableStateFlow(false)
        override suspend fun setDarkMode(dark: Boolean) { darkMode.value = dark }
    }
}
