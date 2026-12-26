package com.trader.core.util.format

/** Platform-independent text rules behind [AppNumberFormat]: digit mapping, bidi isolation and input normalisation. */
object DigitText {

    /** Left-to-right isolate / pop directional isolate (Unicode 6.3, supported by Android's ICU bidi). */
    const val LRI = '\u2066'
    const val PDI = '\u2069'

    private const val ARABIC_ZERO = '\u0660'
    private const val ARABIC_DECIMAL = '\u066B'
    private const val ARABIC_GROUPING = '\u066C'

    /** ASCII digits to Arabic-Indic; other characters are kept. */
    fun arabicIndicDigits(text: String): String {
        val out = StringBuilder(text.length)
        for (ch in text) {
            out.append(
                when (ch) {
                    in '0'..'9' -> ARABIC_ZERO + (ch - '0')
                    else -> ch
                }
            )
        }
        return out.toString()
    }

    /** Arabic-Indic digits and separators for a US-formatted number. */
    fun arabicIndicNumber(usFormatted: String): String {
        val out = StringBuilder(usFormatted.length)
        for (ch in usFormatted) {
            out.append(
                when (ch) {
                    in '0'..'9' -> ARABIC_ZERO + (ch - '0')
                    '.' -> ARABIC_DECIMAL
                    ',' -> ARABIC_GROUPING
                    else -> ch
                }
            )
        }
        return out.toString()
    }

    /** Wraps [text] in a left-to-right isolate. */
    fun isolate(text: String): String = "$LRI$text$PDI"

    /** The normalization used by [parseNumber]: digits to ASCII, separators to '.', marks removed. */
    fun normalizeDigits(input: String): String {
        val out = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '\u0660'..'\u0669' -> out.append('0' + (ch - '\u0660'))
                in '\u06F0'..'\u06F9' -> out.append('0' + (ch - '\u06F0'))
                '\u066C' -> Unit // Arabic thousands separator
                '\u066B', '\u060C', ',' -> out.append('.')
                '\u2066', '\u2067', '\u2068', '\u2069', '\u200E', '\u200F', '\u061C' -> Unit
                '\u2212' -> out.append('-') // minus sign
                else -> out.append(ch)
            }
        }
        return out.toString().trim()
    }
}
