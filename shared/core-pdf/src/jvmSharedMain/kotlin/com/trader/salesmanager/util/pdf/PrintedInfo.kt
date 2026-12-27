package com.trader.salesmanager.util.pdf

import com.trader.core.util.format.AppNumberFormat

/** Footer text of every document: when it was printed and "page X of Y". */
internal fun printedInfo(printedAt: Long, page: Int, total: Int): String =
    "طُبع ${AppNumberFormat.dateTime(printedAt)} · ${AppNumberFormat.pageOf(page, total)}"
