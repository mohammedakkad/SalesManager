package com.trader.salesmanager.desktop

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.trader.core.domain.repository.ThemeSettings
import com.trader.salesmanager.ui.components.SalesTrendChart
import com.trader.salesmanager.ui.components.compactAmount
import com.trader.salesmanager.ui.theme.Emerald500
import com.trader.salesmanager.ui.theme.SalesManagerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.Image
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The shared chart as the desktop draws it, right to left. The image is kept as a report. */
class SalesTrendChartTest {
    @get:Rule val ui = createComposeRule()

    @Test fun theFirstDayIsOnTheRightAndTheCurveFollowsTheValues() {
        val curve = curve(draw(listOf(0.0, 900.0, 1_100.0, 1_000_000.0, 1_300.0, 1_400.0, 1_100_000.0), "week"))
        // The largest value belongs to the last day, so the highest point is at the left end.
        assertTrue(curve.minBy { it.second }.first < WIDTH * 0.2f)
        assertTrue(curve.first { it.first > WIDTH * 0.75f }.second > HEIGHT * 0.7f)
    }

    @Test fun aNegativeDayIsDrawnBelowZeroInsideTheChart() {
        val curve = curve(draw(listOf(300.0, -100.0, 300.0), "negative"))
        assertTrue(curve.maxOf { it.second } < HEIGHT * 0.95f)
        val middle = curve.filter { it.first in (WIDTH * 2 / 5)..(WIDTH / 2) }.maxOf { it.second }
        assertEquals(curve.maxOf { it.second }, middle)
    }

    @Test fun oneDayIsAPoint() = assertTrue(curve(draw(listOf(5.0), "single")).isNotEmpty())

    @Test fun anEmptyWeekDrawsNothing() = assertTrue(curve(draw(emptyList(), "empty")).isEmpty())

    private fun draw(values: List<Double>, name: String): PixelMap {
        ui.setContent { Themed { SalesTrendChart(values, DAYS.take(values.size), ::compactAmount, "chart", Modifier.size(WIDTH.dp, HEIGHT.dp)) } }
        ui.waitForIdle()
        val image = ui.onNodeWithContentDescription("chart").captureToImage()
        File("build/reports/screenshots").apply { mkdirs() }.resolve("sales-chart-$name.png")
            .writeBytes(checkNotNull(Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData()).bytes)
        return image.toPixelMap()
    }

    @Composable private fun Themed(content: @Composable () -> Unit) = SalesManagerTheme(LightTheme) { Surface(content = content) }

    private fun curve(pixels: PixelMap) = (0 until pixels.width).flatMap { x ->
        (0 until pixels.height).filter { y -> pixels[x, y].isNear(Emerald500) }.map { y -> x to y }
    }

    private fun Color.isNear(other: Color) =
        abs(red - other.red) < 0.03f && abs(green - other.green) < 0.03f && abs(blue - other.blue) < 0.03f

    private object LightTheme : ThemeSettings {
        override val darkMode = MutableStateFlow(false)
        override suspend fun setDarkMode(dark: Boolean) = Unit
    }

    private companion object {
        const val WIDTH = 480
        const val HEIGHT = 210
        val DAYS = listOf("السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة")
    }
}
