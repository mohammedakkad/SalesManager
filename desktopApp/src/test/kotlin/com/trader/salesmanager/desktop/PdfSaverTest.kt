package com.trader.salesmanager.desktop

import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.util.pdf.CustomerStatementPdfGenerator
import com.trader.salesmanager.util.pdf.core.PdfPageSink
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfSaverTest {
    @get:Rule val folder = TemporaryFolder()
    private val opened = mutableListOf<File>()
    private val statement = { sink: PdfPageSink ->
        val rows = listOf(Transaction(id = 1, customerId = 7, amount = 2.0, isPaid = false))
        CustomerStatementPdfGenerator.render(CustomerStatementPdfGenerator.StatementPdfData(Customer(7, "سامر"), rows, "المتجر"), sink)
        Unit
    }

    @Test fun writesTheChosenFileWithTheAppsFontsAndShowsItsFolder() = runBlocking {
        val suggested = mutableListOf<String>()
        val saver = PdfSaver({ suggested += it; File(folder.root, it) }, { opened += it })
        val file = saver.save("كشف حساب: سامر/2026", statement)!!
        assertEquals(listOf("كشف حساب_ سامر_2026.pdf"), suggested)
        assertEquals("%PDF-", file.readBytes().decodeToString(0, 5))
        assertTrue(file.length() > 10_000, "The fonts are inside the file")
        assertEquals(listOf(file), opened)
        assertEquals(listOf(file.name), folder.root.list()!!.toList())
    }

    @Test fun cancellingWritesAndOpensNothing() = runBlocking {
        assertNull(PdfSaver({ null }, { opened += it }).save("x") { error("Nothing to draw") })
        assertTrue(opened.isEmpty() && folder.root.list()!!.isEmpty())
    }

    @Test fun aFolderThatCannotBeOpenedDoesNotLoseTheFile() = runBlocking {
        val file = PdfSaver({ File(folder.root, it) }, { throw IOException("no file manager") }).save("x", statement)
        assertTrue(file!!.isFile)
    }

    @Test fun aFileThatCannotBeWrittenIsReported() {
        val taken = File(folder.root, "taken.pdf").apply { mkdirs(); File(this, "inside").writeText("x") }
        assertFailsWith<IOException> { runBlocking { PdfSaver({ taken }, { opened += it }).save("x", statement) } }
        assertTrue(opened.isEmpty())
    }

    @Test fun namesAreValidOnWindowsAndNeverReplaceAnUnconfirmedFile() {
        assertEquals("فاتورة_9.pdf", pdfFileName("فاتورة_9.pdf"))
        assertEquals("a_b_c.pdf", pdfFileName("a\\b?c. "))
        assertEquals("document.pdf", pdfFileName(" . "))
        val typed = File(folder.root, "كشف")
        assertEquals("كشف.pdf", withPdfExtension(typed).name)
        File(folder.root, "كشف.pdf").writeText("old")
        assertEquals("كشف (2).pdf", withPdfExtension(typed).name)
        assertEquals("كشف.PDF", withPdfExtension(File(folder.root, "كشف.PDF")).name)
        assertTrue(documentsFolder().isDirectory)
    }
}
