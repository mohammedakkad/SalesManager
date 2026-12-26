package com.trader.salesmanager.util.pdf.core

import java.awt.EventQueue
import java.awt.print.PrinterJob
import java.io.File
import org.apache.pdfbox.Loader
import org.apache.pdfbox.printing.PDFPageable

/** Prints a PDF file through the system's print dialog. */
object DesktopPdfPrinter {
    /**
     * False when the user cancelled. Call it from a background thread.
     * @throws java.awt.print.PrinterException when printing fails, for example without a printer.
     */
    fun print(file: File, jobName: String): Boolean = Loader.loadPDF(file).use { document ->
        val job = PrinterJob.getPrinterJob()
        job.jobName = jobName
        job.setPageable(PDFPageable(document))
        var confirmed = false
        EventQueue.invokeAndWait { confirmed = job.printDialog() }
        if (confirmed) job.print()
        confirmed
    }
}
