package com.trader.salesmanager.desktop

import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.CustomerEntity
import com.trader.core.data.repository.LAST_BACKUP_AT_PREFERENCE
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.model.UnitType
import com.trader.salesmanager.ui.settings.backup.BackupLedger
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsUiState
import java.io.File
import java.net.URI
import java.util.zip.ZipFile
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopActionsTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val said = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val messages = java.util.concurrent.CopyOnWriteArrayList<Message>()
    private val say: (Message) -> Unit = { said += it.text; messages += it }
    private val sale = TransactionDetailsUiState(Transaction(id = 9, customerId = 7, customerName = "سامر", amount = 40.0, isPaid = true))

    @Before fun setUp() = Dispatchers.setMain(Dispatchers.Default)
    @After fun cleanUp() { scope.cancel(); Dispatchers.resetMain() }

    private fun until(done: () -> Boolean) = runBlocking { withTimeout(20_000) { while (!done()) kotlinx.coroutines.delay(20) } }

    @Test fun theInvoiceIsPrintedFromAPdfThatIsRemovedAfterwards() {
        var printed: Triple<String, String, File>? = null
        val actions = DesktopActions(scope, say, printer = { file, name ->
            printed = Triple(name, file.readBytes().decodeToString(0, 5), file); true
        })
        actions.printInvoice(sale, "المتجر")
        until { !actions.isExporting }
        val (name, start, file) = assertNotNull(printed)
        assertEquals("فاتورة_9" to "%PDF-", name to start)
        assertTrue(!file.exists() && said.isEmpty())
    }

    @Test fun aMissingPrinterIsSaid() {
        val actions = DesktopActions(scope, say, printer = { _, _ -> throw java.awt.print.PrinterException() })
        actions.printInvoice(sale, "المتجر")
        until { !actions.isExporting }
        assertEquals(listOf("تعذّرت الطباعة. تأكد من توصيل الطابعة."), said)
    }

    @Test fun theStockIsSavedAsAWorkbook() {
        val excel = FileSaver("x", ".xlsx", { File(folder.root, it) }, { })
        val product = ProductWithUnits(Product("p", name = "أرز"), listOf(ProductUnit("u", "p", UnitType.WEIGHT, "kg", price = 5.0)))
        val actions = DesktopActions(scope, say, excel = excel)
        actions.saveStock(listOf(product), "المتجر")
        until { !actions.isExporting }
        ZipFile(File(folder.root, "تقرير_المخزون.xlsx")).use { assertNotNull(it.getEntry("xl/worksheets/sheet1.xml")) }
        assertEquals(1, folder.root.list()!!.size)
    }

    @Test fun aSavedFileIsToldAndOpenedFromTheMessage() {
        val opened = mutableListOf<File>()
        var missing = false
        val pdf = PdfSaver({ File(folder.root, it) }, { })
        val actions = DesktopActions(scope, say, pdf, openFile = { if (missing) throw java.io.IOException() else opened += it })
        actions.saveInvoice(sale, "المتجر")
        until { messages.isNotEmpty() }
        assertEquals("تم حفظ الملف: فاتورة_9.pdf" to "فتح الملف", messages[0].text to messages[0].action)
        messages[0].onAction()
        assertEquals(listOf(File(folder.root, "فاتورة_9.pdf")), opened)
        missing = true
        messages[0].onAction()
        assertEquals("لا يوجد برنامج لفتح هذا الملف", said.last())
    }

    @Test fun nothingIsToldWhenNoPlaceWasChosen() {
        val actions = DesktopActions(scope, say, PdfSaver({ null }, { }))
        actions.saveInvoice(sale, "المتجر")
        until { !actions.isExporting }
        assertEquals(emptyList<String>(), said.toList())
    }

    @Test fun textGoesToWhatsAppAndAMissingProgramIsSaid() {
        val links = mutableListOf<URI>()
        DesktopActions(scope, say, browse = { links += it }).shareText("فاتورة 1 & 2")
        assertEquals("text=فاتورة 1 & 2", links.single().query)
        DesktopActions(scope, say, browse = { throw UnsupportedOperationException() }).open("tel:1")
        assertEquals(1, said.size)
    }

    @Test fun aBackupIsSavedEncryptedAndRestoredOnlyWithItsPasswordAndAConfirmation() = runBlocking {
        val database = openDesktopDatabase(File(folder.root, "shop.db"))
        try {
            val store = createDesktopDataStore(File(folder.root, "s.preferences_pb"), scope)
            val file = File(folder.root, "b.smbk")
            val model = DesktopBackupViewModel(BackupLedger(database, "", { "M1" }), store, FileSaver("x", ".smbk", { file }, { }), { file })
            val id = database.customerDao().insertCustomer(CustomerEntity(name = "سامر"))
            model.requestExport()
            model.export("fixture-1", "fixture-2")
            assertEquals("كلمتا المرور غير متطابقتين", model.state.value.message)
            model.export("fixture-1", "fixture-1")
            until { !model.state.value.isExporting }
            assertEquals("تم حفظ النسخة الاحتياطية", model.state.value.message)
            assertNotNull(store.data.first()[LAST_BACKUP_AT_PREFERENCE])
            assertTrue("سامر" !in file.readBytes().decodeToString())

            database.customerDao().deleteCustomer(database.customerDao().getCustomerById(id)!!)
            model.chooseImport(); until { model.state.value.locked != null }
            model.messageShown(); model.unlock("wrong"); until { model.state.value.message != null }
            assertEquals("كلمة المرور غير صحيحة أو الملف تالف", model.state.value.message)
            model.chooseImport(); until { model.state.value.locked != null }
            model.unlock("fixture-1"); until { model.state.value.pending != null }
            assertNull(database.customerDao().getCustomerById(id))
            model.messageShown(); model.restore(); until { model.state.value.message != null }
            assertEquals("تم استيراد النسخة الاحتياطية بنجاح", model.state.value.message)
            assertEquals("سامر", database.customerDao().getCustomerById(id)?.name)
        } finally {
            database.close()
        }
    }
}
