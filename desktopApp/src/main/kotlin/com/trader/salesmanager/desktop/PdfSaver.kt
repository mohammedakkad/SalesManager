package com.trader.salesmanager.desktop

import com.trader.salesmanager.ui.theme.SharedFonts
import com.trader.salesmanager.util.pdf.core.DesktopPdfFonts
import com.trader.salesmanager.util.pdf.core.DesktopPdfPageSink
import com.trader.salesmanager.util.pdf.core.PdfPageSink
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "حفظ PDF" on the desktop: asks for a place, starting in Documents, writes the document and opens its folder. */
class PdfSaver(
    private val choose: suspend (suggestedName: String) -> File? = { askWhereToSave("حفظ PDF", it) },
    private val openFolder: (File) -> Unit = ::showInFolder,
    private val background: CoroutineDispatcher = Dispatchers.IO
) {
    /**
     * The saved file, or null when the user cancelled.
     * @throws java.io.IOException when the file cannot be written, for example because a PDF reader has it open.
     */
    suspend fun save(name: String, render: (PdfPageSink) -> Unit): File? {
        val chosen = choose(pdfFileName(name)) ?: return null
        return withContext(background) {
            val file = withPdfExtension(chosen)
            writePdf(file, render)
            // The document is safe by now; a desktop without a file manager must not turn that into an error.
            try { openFolder(file) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            file
        }
    }
}

private val pdfFonts by lazy { DesktopPdfFonts(SharedFonts.regular(), SharedFonts.bold()) }

internal fun writePdf(file: File, render: (PdfPageSink) -> Unit) {
    DesktopPdfPageSink(pdfFonts).use { sink ->
        render(sink)
        sink.writeTo(file)
    }
}

/** A name that Windows accepts, ending in .pdf. */
internal fun pdfFileName(name: String): String = fileName(name, ".pdf")

internal fun withPdfExtension(chosen: File): File = withExtension(chosen, ".pdf")
