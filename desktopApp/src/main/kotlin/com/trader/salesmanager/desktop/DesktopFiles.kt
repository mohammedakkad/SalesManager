package com.trader.salesmanager.desktop

import com.trader.salesmanager.util.pdf.core.DesktopPdfPrinter
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import javax.swing.filechooser.FileSystemView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the pages ask of the computer. The tests answer themselves, instead of opening windows that wait for a person. */
class Computer(
    val whereToSave: suspend (title: String, suggestedName: String) -> File? = ::askWhereToSave,
    val whatToOpen: suspend (title: String) -> File? = ::askWhatToOpen,
    val showFolder: (File) -> Unit = ::showInFolder,
    val print: (File, String) -> Boolean = DesktopPdfPrinter::print,
    val browse: (URI) -> Unit = { Desktop.getDesktop().browse(it) },
    val openFile: (File) -> Unit = { Desktop.getDesktop().open(it) }
) {
    internal fun saver(title: String, extension: String) = FileSaver(title, extension, { whereToSave(title, it) }, showFolder)
}

/** Asks for a place, writes a file there as a whole or not at all, and opens its folder. */
class FileSaver(
    private val title: String,
    private val extension: String,
    private val choose: suspend (suggestedName: String) -> File? = { askWhereToSave(title, it) },
    private val openFolder: (File) -> Unit = ::showInFolder,
    private val background: CoroutineDispatcher = Dispatchers.IO
) {
    /** The saved file, or null when the user cancelled. */
    suspend fun save(name: String, write: suspend (File) -> Unit): File? {
        val chosen = choose(fileName(name, extension)) ?: return null
        return withContext(background) {
            val file = withExtension(chosen, extension).absoluteFile
            val part = Files.createTempFile(file.parentFile.toPath(), ".export-", ".part")
            try {
                write(part.toFile())
                Files.move(part, file.toPath(), REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(part)
            }
            try { openFolder(file) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            file
        }
    }
}

/** A name that Windows accepts, ending in [extension]. */
internal fun fileName(name: String, extension: String): String {
    val base = name.removeSuffix(extension).map { if (it < ' ' || it in "\\/:*?\"<>|") '_' else it }.joinToString("").trim(' ', '.').take(120)
    return "${base.ifEmpty { "document" }}$extension"
}

/**
 * The dialog confirms replacing the exact name that was typed. When the extension has to be added, nobody was asked
 * about that file, so a number keeps an existing one.
 */
internal fun withExtension(chosen: File, extension: String): File {
    if (chosen.name.endsWith(extension, ignoreCase = true)) return chosen
    return generateSequence(1) { it + 1 }
        .map { File(chosen.parentFile, if (it == 1) "${chosen.name}$extension" else "${chosen.name} ($it)$extension") }
        .first { !it.exists() }
}

/** The Documents folder of the user, also when Windows keeps it in OneDrive. */
internal fun documentsFolder(): File = FileSystemView.getFileSystemView().defaultDirectory

/** The system's own save dialog. */
internal suspend fun askWhereToSave(title: String, suggestedName: String): File? = fileDialog(title, FileDialog.SAVE, suggestedName)

/** The system's own open dialog. */
internal suspend fun askWhatToOpen(title: String): File? = fileDialog(title, FileDialog.LOAD, null)

private suspend fun fileDialog(title: String, mode: Int, name: String?): File? = withContext(Dispatchers.IO) {
    var chosen: File? = null
    EventQueue.invokeAndWait {
        val dialog = FileDialog(Frame.getFrames().firstOrNull { it.isActive }, title, mode)
        dialog.directory = documentsFolder().path
        dialog.file = name
        dialog.isVisible = true // returns when the dialog closes
        chosen = dialog.file?.let { File(dialog.directory, it) }
        dialog.dispose()
    }
    chosen
}

internal fun showInFolder(file: File) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    when {
        desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR) -> desktop.browseFileDirectory(file)
        desktop.isSupported(Desktop.Action.OPEN) -> desktop.open(file.parentFile)
    }
}
