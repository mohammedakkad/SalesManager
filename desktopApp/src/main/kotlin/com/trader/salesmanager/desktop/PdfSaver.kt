package com.trader.salesmanager.desktop

import com.trader.salesmanager.ui.theme.SharedFonts
import com.trader.salesmanager.util.pdf.core.DesktopPdfFonts
import com.trader.salesmanager.util.pdf.core.DesktopPdfPageSink
import com.trader.salesmanager.util.pdf.core.PdfPageSink
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.filechooser.FileSystemView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "حفظ PDF" on the desktop: asks for a place, starting in Documents, writes the document and opens its folder.
 * The screens call it with the documents of :shared:core-pdf (K7).
 */
class PdfSaver(
    private val choose: suspend (suggestedName: String) -> File? = ::askWhereToSave,
    private val openFolder: (File) -> Unit = ::showInFolder,
    private val background: CoroutineDispatcher = Dispatchers.IO
) {
    private val fonts by lazy { DesktopPdfFonts(SharedFonts.regular(), SharedFonts.bold()) }

    /**
     * The saved file, or null when the user cancelled.
     * @throws java.io.IOException when the file cannot be written, for example because a PDF reader has it open.
     */
    suspend fun save(name: String, render: (PdfPageSink) -> Unit): File? {
        val chosen = choose(pdfFileName(name)) ?: return null
        return withContext(background) {
            val file = withPdfExtension(chosen)
            DesktopPdfPageSink(fonts).use { sink ->
                render(sink)
                sink.writeTo(file)
            }
            // The document is safe by now; a desktop without a file manager must not turn that into an error.
            try { openFolder(file) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            file
        }
    }
}

/** A name that Windows accepts, ending in .pdf. */
internal fun pdfFileName(name: String): String {
    val base = name.removeSuffix(".pdf").map { if (it < ' ' || it in "\\/:*?\"<>|") '_' else it }.joinToString("").trim(' ', '.').take(120)
    return "${base.ifEmpty { "document" }}.pdf"
}

/**
 * The dialog confirms replacing the exact name that was typed. When ".pdf" has to be added, nobody was asked about
 * that file, so a number keeps an existing one.
 */
internal fun withPdfExtension(chosen: File): File {
    if (chosen.name.endsWith(".pdf", ignoreCase = true)) return chosen
    return generateSequence(1) { it + 1 }
        .map { File(chosen.parentFile, if (it == 1) "${chosen.name}.pdf" else "${chosen.name} ($it).pdf") }
        .first { !it.exists() }
}

/** The Documents folder of the user, also when Windows keeps it in OneDrive. */
internal fun documentsFolder(): File = FileSystemView.getFileSystemView().defaultDirectory

/** The system's own save dialog. */
private suspend fun askWhereToSave(suggestedName: String): File? = withContext(Dispatchers.IO) {
    var chosen: File? = null
    EventQueue.invokeAndWait {
        val dialog = FileDialog(Frame.getFrames().firstOrNull { it.isActive }, "حفظ PDF", FileDialog.SAVE)
        dialog.directory = documentsFolder().path
        dialog.file = suggestedName
        dialog.isVisible = true // returns when the dialog closes
        chosen = dialog.file?.let { File(dialog.directory, it) }
        dialog.dispose()
    }
    chosen
}

private fun showInFolder(file: File) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    when {
        desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR) -> desktop.browseFileDirectory(file)
        desktop.isSupported(Desktop.Action.OPEN) -> desktop.open(file.parentFile)
    }
}
