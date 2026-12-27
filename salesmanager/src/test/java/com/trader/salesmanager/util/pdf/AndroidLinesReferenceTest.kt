package com.trader.salesmanager.util.pdf

import android.app.Application
import android.graphics.Paint
import android.text.StaticLayout
import androidx.test.core.app.ApplicationProvider
import com.trader.salesmanager.util.pdf.core.PdfFonts
import com.trader.salesmanager.util.pdf.core.PdfTextPainter
import com.trader.salesmanager.util.pdf.core.install
import com.trader.salesmanager.util.pdf.design.PdfTextStyle
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The desktop has to break lines like Android. This keeps its reference file equal to what Android's StaticLayout
 * does; the desktop's AndroidLineRulesTest reads the same file. The columns are: text, box width, font size, weight,
 * maximum lines, then the results: height, width of each line, drawn text of each line.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidLinesReferenceTest {
    @Test fun theDesktopReferenceIsWhatAndroidDraws() {
        PdfFonts.install(ApplicationProvider.getApplicationContext())
        val painter = PdfTextPainter()
        val reference = File("../shared/core-pdf/src/desktopTest/resources/android-lines.tsv").readLines()
        val actual = reference.map { row ->
            val input = row.split('\t').take(5)
            val text = Regex("\\\\u([0-9a-f]{4})").replace(input[0].replace("\\n", "\n")) { it.groupValues[1].toInt(16).toChar().toString() }
            val style = PdfTextStyle(input[2].toFloat(), input[3] == "bold")
            // The app leaves hinting on, which rounds the widths of letters to whole points. The desktop uses the exact
            // widths, so this compares the rules for breaking lines, not the widths (ADR-0004, result of K6.4).
            painter.paint(style, 0).hinting = Paint.HINTING_OFF
            val layout = painter.layout(text, input[1].toFloat(), style, 0, maxLines = input[4].toInt())
            val widths = (0 until layout.lineCount).joinToString(" ") {
                // Android counts a cut-off line feed as part of the line's width; it draws nothing for it.
                val cutLineFeed = it == layout.lineCount - 1 && layout.getLineEnd(it).let { end -> end > 0 && end > layout.getLineStart(it) && text[end - 1] == '\n' }
                if (cutLineFeed) "-" else String.format(Locale.ROOT, "%.2f", layout.getLineMax(it))
            }
            (input + listOf(layout.height.toString(), widths, (0 until layout.lineCount).joinToString("|") { drawn(text, layout, it) })).joinToString("\t")
        }
        File("build/android-lines.tsv").writeText(actual.joinToString("\n", postfix = "\n"))
        assertEquals(reference.joinToString("\n"), actual.joinToString("\n"))
    }

    private fun drawn(text: String, layout: StaticLayout, line: Int): String {
        val start = layout.getLineStart(line)
        val shown = if (layout.getEllipsisCount(line) > 0) text.substring(start, start + layout.getEllipsisStart(line)) + "…"
        else text.substring(start, layout.getLineEnd(line)).trimEnd(' ', '\n')
        return shown.map { if (it.code == 0xA0 || it.code == 0xAD || it in '\u2000'..'\u2010' || it in '\u2066'..'\u2069') "\\u%04x".format(it.code) else it.toString() }.joinToString("")
    }
}
