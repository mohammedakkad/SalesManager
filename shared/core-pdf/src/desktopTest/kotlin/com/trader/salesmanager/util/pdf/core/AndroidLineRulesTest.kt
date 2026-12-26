package com.trader.salesmanager.util.pdf.core

import com.trader.salesmanager.util.pdf.design.PdfTextStyle
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Compares the desktop's lines with those that Android made; AndroidLinesReferenceTest (:salesmanager) keeps the file true. */
class AndroidLineRulesTest {
    private class Case(val name: String, val text: String, val width: Float, val style: PdfTextStyle, val maxLines: Int, val result: List<String>)

    // Git on Windows checks the file out with CRLF.
    private val cases = checkNotNull(javaClass.getResource("/android-lines.tsv")).readText().trimEnd('\r', '\n').lines().map { row ->
        val c = row.split('\t')
        val text = Regex("\\\\u([0-9a-f]{4})").replace(c[0].replace("\\n", "\n")) { it.groupValues[1].toInt(16).toChar().toString() }
        Case(c.take(5).joinToString(" / "), text, c[1].toFloat(), PdfTextStyle(c[2].toFloat(), c[3] == "bold"), c[4].toInt(), c.drop(5))
    }

    @Test fun everyParagraphHasAndroidsLinesAndHeight() {
        assertTrue(cases.size > 500)
        val measurer = DesktopPdfTextMeasurer(TestFonts.bundled)
        val differences = cases.mapNotNull { case ->
            val layout = measurer.layout(case.text, case.width, case.style, 0, PdfAlignment.START, case.maxLines) as DesktopPdfTextLayout
            val lines = layout.lines.joinToString("|") { line ->
                line.text.map { if (it.code == 0xA0 || it.code == 0xAD || it in '\u2000'..'\u2010' || it in '\u2066'..'\u2069') "\\u%04x".format(it.code) else it.toString() }.joinToString("")
            }
            val widths = case.result[1].split(' ').map { it.toFloatOrNull() }
            when {
                lines != case.result[2] -> "${case.name}\n  Android: ${case.result[2]}\n  desktop: $lines"
                layout.height.toString() != case.result[0] -> "${case.name}: height ${layout.height}, Android ${case.result[0]}"
                layout.lines.zip(widths).any { (line, width) -> width != null && abs(line.width - width) > 0.1f + width * WIDTH_TOLERANCE } ->
                    "${case.name}: widths ${layout.lines.joinToString(" ") { String.format(Locale.ROOT, "%.2f", it.width) }}, Android ${case.result[1]}"
                else -> null
            }
        }
        java.io.File("build/line-differences.txt").writeText(differences.joinToString("\n"))
        assertEquals("${differences.size} of ${cases.size} differ:\n${differences.take(20).joinToString("\n")}", 0, differences.size)
    }

    private companion object {
        /** Android rounds its text scale, so its widths are slightly smaller. */
        const val WIDTH_TOLERANCE = 0.001f
    }
}
