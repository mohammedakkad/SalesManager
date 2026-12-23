package com.trader.salesmanager.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import com.trader.core.domain.repository.ThemeSettings
import com.trader.salesmanager.ui.theme.DarkBackground
import com.trader.salesmanager.ui.theme.LightBackground
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow

class AppRootSmokeTest {
    @Test
    fun resourcesArePackaged() {
        val names = listOf("icon.png", "licenses/IBMPlexSansArabic-OFL.txt") +
            listOf("regular", "medium", "semibold", "bold").map { "composeResources/com.trader.salesmanager.sharedui.resources/font/ibm_plex_sans_arabic_$it.ttf" }
        names.forEach { assertNotNull(javaClass.classLoader.getResource(it), it) }
    }

    @Test
    fun opensAndDrawsTheTitleOnTheRightSide() {
        val scene = ImageComposeScene(WIDTH, HEIGHT, Density(1f)) { AppRoot(StoredTheme(dark = false)) }
        try {
            val image = scene.render()
            // Kept as a build report so the Windows rendering can be checked by eye in CI.
            File("build/reports/screenshots").apply { mkdirs() }
                .resolve("app-root.png").writeBytes(checkNotNull(image.encodeToData()).bytes)

            val pixels = image.toComposeImageBitmap().toPixelMap()
            val background = pixels[0, 0]
            val inked = (0 until WIDTH).filter { x -> (0 until HEIGHT).any { y -> pixels[x, y] != background } }
            assertTrue(inked.isNotEmpty(), "nothing was drawn")
            assertTrue(inked.first() > WIDTH / 2, "title is not right aligned (RTL): first ink at x=${inked.first()}")
        } finally {
            scene.close()
        }
    }

    @Test
    fun followsTheStoredAppearanceAndItsChange() {
        val theme = StoredTheme(dark = true)
        val scene = ImageComposeScene(WIDTH, HEIGHT, Density(1f)) { AppRoot(theme) }
        try {
            assertEquals(DarkBackground, scene.render().toComposeImageBitmap().toPixelMap()[0, 0])
            theme.darkMode.value = false
            // The change reaches the scene asynchronously: draw frames until it is visible.
            val deadline = System.nanoTime() + 5_000_000_000
            var frame = 1L
            var background = DarkBackground
            while (background == DarkBackground && System.nanoTime() < deadline) {
                background = scene.render(frame++ * 16_000_000).toComposeImageBitmap().toPixelMap()[0, 0]
                Thread.sleep(5)
            }
            assertEquals(LightBackground, background)
        } finally {
            scene.close()
        }
    }

    private class StoredTheme(dark: Boolean) : ThemeSettings {
        override val darkMode = MutableStateFlow(dark)
        override suspend fun setDarkMode(dark: Boolean) { darkMode.value = dark }
    }

    private companion object {
        const val WIDTH = 800
        const val HEIGHT = 120
    }
}
