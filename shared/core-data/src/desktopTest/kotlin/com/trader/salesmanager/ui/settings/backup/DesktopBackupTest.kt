package com.trader.salesmanager.ui.settings.backup

import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.CustomerEntity
import com.trader.core.data.local.entity.TransactionEntity
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

/** `android-backup-fixture.smbk` was exported by the Android BackupManager before the format code became shared. */
class DesktopBackupTest {
    private val root = kotlin.io.path.createTempDirectory("desktop-backup").toFile()
    private val opened = mutableListOf<AppDatabase>()
    private val password = "fixture-password".toCharArray()

    private fun database(name: String) = openDesktopDatabase(File(root, name)).also(opened::add)
    private fun androidFixture() = checkNotNull(javaClass.getResourceAsStream("/android-backup-fixture.smbk")).use { it.readBytes() }

    @AfterTest fun cleanUp() { opened.forEach { it.close() }; root.deleteRecursively() }

    @Test fun anAndroidBackupRestoresOnDesktop() = runBlocking {
        val db = database("restored.db")
        BackupLedger(db, "fixture").restore(BackupArchive.open(androidFixture(), password))

        val customer = db.customerDao().getCustomerById(7)
        assertEquals("عميل تجريبي" to "0590000000", customer?.name to customer?.phone)
        val sale = db.transactionDao().getTransactionById(8)!!
        assertEquals(listOf(75.5, 100.0), listOf(sale.amount, sale.originalAmount))
        assertEquals("PARTIALLY_RETURNED", sale.returnStatus)
        assertEquals("ملاحظة", sale.note)
        val unit = db.productDao().getAllWithUnitsOnce().single().units.single()
        assertEquals(listOf(10.25, 6.0, 2.5), listOf(unit.price, unit.costPrice, unit.quantityInStock))
        assertEquals(75.0, db.invoiceItemDao().getAllOnce().single().totalPrice)
        // The receipt of a deleted sale reserved id 50, so the next sale must come after it.
        assertEquals(51L, db.transactionDao().insertTransaction(TransactionEntity(customerId = 7, amount = 1.0, isPaid = true)))
    }

    @Test fun aDesktopBackupRoundTripsEveryExportedRow() = runBlocking {
        val source = database("source.db")
        BackupLedger(source, "fixture").restore(BackupArchive.open(androidFixture(), password))
        val exported = BackupLedger(source, "fixture").collect()

        val target = database("target.db")
        BackupLedger(target, "fixture").restore(BackupArchive.open(BackupArchive.seal(exported, password), password))

        assertEquals(exported.copy(exportedAt = 0), BackupLedger(target, "fixture").collect().copy(exportedAt = 0))
    }

    @Test fun aRejectedRestoreLeavesTheDesktopDataUntouched() = runBlocking {
        val db = database("kept.db")
        db.customerDao().upsertCustomer(CustomerEntity(id = 3, name = "kept", createdAt = 1))
        val orphan = BackupPayload(customers = listOf(CustomerEntity(id = 1, name = "other", createdAt = 0)),
            transactions = listOf(TransactionEntity(id = 99, customerId = 999, amount = 1.0, isPaid = false)))
        assertFailsWith<Exception> { BackupLedger(db, "fixture").restore(orphan) }
        assertEquals("kept", db.customerDao().getCustomerById(3)?.name)
    }

    @Test fun aWrongPasswordIsRejected() {
        assertFailsWith<BackupException.WrongPasswordOrCorrupted> { BackupArchive.open(androidFixture(), "wrong".toCharArray()) }
    }
}
