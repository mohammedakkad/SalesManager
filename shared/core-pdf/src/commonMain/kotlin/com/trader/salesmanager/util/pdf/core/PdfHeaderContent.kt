package com.trader.salesmanager.util.pdf.core

/**
 * What the shared header/footer show on every page.
 * @param documentNumber already formatted (isolated) identifier, or null.
 * @param pageInfo footer text of a page, e.g. "printed at ... page 1 of 3".
 * @param details short key/value lines printed in the first-page header (e.g. the month).
 */
data class PdfHeaderContent(
    val storeName: String,
    val documentTitle: String,
    val documentNumber: String? = null,
    val details: List<String> = emptyList(),
    val logo: PdfImage? = null,
    val pageInfo: (page: Int, total: Int) -> String = { _, _ -> "" }
)
