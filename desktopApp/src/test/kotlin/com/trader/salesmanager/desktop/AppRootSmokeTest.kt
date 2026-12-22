package com.trader.salesmanager.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AppRootSmokeTest {
    @Test
    fun resourcesArePackaged() {
        val names = listOf("icon.png", "licenses/IBMPlexSansArabic-OFL.txt") +
            listOf("regular", "medium", "semibold", "bold").map { "font/ibm_plex_sans_arabic_$it.ttf" }
        names.forEach { assertNotNull(javaClass.classLoader.getResource(it), it) }
    }

    @Test
    fun opensAndDrawsTheTitleOnTheRightSide() {
        val scene = ImageComposeScene(WIDTH, HEIGHT, Density(1f)) { AppRoot() }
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

    private companion object {
        const val WIDTH = 800
        const val HEIGHT = 120
    }
}
