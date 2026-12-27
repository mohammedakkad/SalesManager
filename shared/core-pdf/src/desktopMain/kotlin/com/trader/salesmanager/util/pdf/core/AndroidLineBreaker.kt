package com.trader.salesmanager.util.pdf.core

import java.text.BreakIterator
import java.util.Locale
import org.jetbrains.skia.BreakIterator as IcuBreakIterator

/**
 * Splits one paragraph into lines by Android's rules (greedy, no hyphenation), so that a document has the same rows
 * and pages on both platforms. AndroidLineRulesTest compares it with lines that Android's StaticLayout made.
 */
internal object AndroidLineBreaker {
    /** Ends of the lines. [advances] holds the width of each character, zero inside a cluster. */
    fun lineEnds(text: String, advances: FloatArray, width: Float): List<Int> {
        val ends = mutableListOf<Int>()
        var start = 0
        var previous = 0
        var previousOutsideAddress = 0
        for ((end, insideAddress) in wordEnds(text)) {
            while (visibleWidth(text, advances, start, end) > width + TOLERANCE) {
                // An address moves to the next line as a whole, and is cut only when it does not fit there either.
                val next = when {
                    previousOutsideAddress > start -> previousOutsideAddress
                    previous > start -> previous
                    else -> characterBreak(text, advances, start, end, width)
                }
                if (next >= end) break // one character that is wider than the line
                ends += next
                start = next
                previous = start // the places before the overflow count only once, also those inside an address
            }
            previous = end
            if (!insideAddress) previousOutsideAddress = end
        }
        ends += text.length
        return ends
    }

    /** Spaces at the end of a line do not count. */
    fun visibleEnd(text: String, start: Int, end: Int): Int {
        var last = end
        while (last > start && text[last - 1] == ' ') last--
        return last
    }

    private fun visibleWidth(text: String, advances: FloatArray, start: Int, end: Int): Float {
        var sum = 0f
        for (i in start until visibleEnd(text, start, end)) sum += advances[i]
        return sum
    }

    /** A word that is wider than the line is cut after as many characters as fit, and at least one. */
    private fun characterBreak(text: String, advances: FloatArray, start: Int, end: Int, width: Float): Int {
        val characters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        var best = -1
        var sum = 0f
        for (i in start until end) {
            if (i > start && advances[i] > 0f && characters.isBoundary(i)) {
                if (best >= 0 && sum > width + TOLERANCE) return best
                best = i
            }
            sum += advances[i]
        }
        return if (best < 0 || sum <= width + TOLERANCE) end else best
    }

    private class WordEnd(val offset: Int, val insideAddress: Boolean) {
        operator fun component1() = offset
        operator fun component2() = insideAddress
    }

    /** Places where a line may end, in order; the end of the text is always the last one. */
    private fun wordEnds(text: String): List<WordEnd> {
        // Java's own line rules are older than Android's: they cut before an Arabic comma, for example.
        val words = IcuBreakIterator.makeLineInstance("ar").use { icu ->
            icu.setText(text)
            generateSequence { icu.next() }.takeWhile { it != IcuBreakIterator.DONE }.toCollection(java.util.TreeSet()).apply { add(text.length) }
        }
        fun following(offset: Int) = words.tailSet(offset + 1).firstOrNull() ?: text.length
        val ends = mutableListOf<WordEnd>()
        var last = 0
        var scanned = 0
        var inAddress = false
        while (last < text.length) {
            if (last >= scanned) {
                scanned = last
                while (scanned < text.length && text[scanned] in '!'..'~') scanned++
                inAddress = isAddress(text.substring(last, scanned))
                if (inAddress && scanned !in words) scanned = following(scanned)
            }
            last = if (inAddress) addressBreak(text, last, scanned) else {
                var next = following(last)
                // Android never ends a line after a hyphen that is part of the text.
                while (next < text.length && text[next - 1] in HYPHENS) next = following(next)
                next
            }
            ends += WordEnd(last, inAddress && last < scanned)
        }
        return ends
    }

    private fun isAddress(word: String) = '@' in word || "://" in word

    /** Inside an e-mail address or a link: after ":", "=", "&" and "//", and before most other punctuation. */
    private fun addressBreak(text: String, from: Int, end: Int): Int {
        for (i in from + 1 until end) {
            val before = text[i - 1]
            val next = text[i]
            if (before in ":=&") return i
            if (before == '/' && i >= from + 2 && text[i - 2] == '/') return i
            if (before == '-') continue
            if (next in "~.,-_?#%=&") return i
            if (next == '/' && before != '/' && text.getOrNull(i + 1).let { it != '/' || i + 1 >= end }) return i
        }
        return end
    }

    private const val TOLERANCE = 0.001f
    private const val HYPHENS = "-\u00AD\u058A\u05BE\u1400\u2010\u2013\u2027\u2E17\u2E40"
}
