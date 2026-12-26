package com.trader.salesmanager.ui.settings.backup

import com.google.gson.Gson
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.*
import com.trader.core.domain.model.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

/** A backup is a file that somebody can send to a merchant, so it may hold anything. */
class HostileBackupTest {
    private val root = kotlin.io.path.createTempDirectory("hostile-backup").toFile()
    private val limit = BackupArchive.mostBytes

    @AfterTest fun clean() { BackupArchive.mostBytes = limit; root.deleteRecursively() }

    private fun zip(json: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY)); it.write(json.toByteArray()); it.closeEntry() }
    }.toByteArray()

    private val shop = BackupPayload(customers = listOf(CustomerEntity(id = 1, name = "أحمد", createdAt = 0)),
        transactions = listOf(TransactionEntity(id = 8, customerId = 1, amount = 5.0, isPaid = false)))

    @Test fun aSmallFileThatUnpacksToALotIsRefused() {
        BackupArchive.mostBytes = 1_000_000
        val bomb = zip("{\"schemaVersion\":22,\"customers\":[],\"x\":\"" + "0".repeat(5_000_000) + "\"}")
        check(bomb.size < 100_000)
        assertFailsWith<BackupException.TooLarge> { BackupArchive.open(bomb, null) }
        assertFailsWith<BackupException.TooLarge> { BackupArchive.read(ByteArray(1_000_001).inputStream()) }
        assertEquals(1_000_000, BackupArchive.read(ByteArray(1_000_000).inputStream()).size)
        assertEquals(shop.customers, BackupArchive.open(zip(Gson().toJson(shop)), null).customers)
    }

    @Test fun whatIsNextToTheBackupInTheFileCountsAsWell() {
        BackupArchive.mostBytes = 1_000_000
        fun file(size: Int, name: String) = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("picture.png")); zip.write(ByteArray(size)); zip.closeEntry()
                zip.putNextEntry(ZipEntry("other.json")); zip.write("{}".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry(name)); zip.write(Gson().toJson(shop).toByteArray()); zip.closeEntry()
            }
        }.toByteArray()
        assertEquals(shop.customers, BackupArchive.open(file(1_000, BACKUP_JSON_ENTRY), null).customers)
        assertEquals(shop.customers, BackupArchive.open(file(1_000, "folder/$BACKUP_JSON_ENTRY"), null).customers)
        assertFailsWith<BackupException.TooLarge> { BackupArchive.open(file(5_000_000, BACKUP_JSON_ENTRY), null) }
    }

    @Test fun aSaleWithTheLastPossibleNumberIsRefusedBecauseNoOtherCouldFollow() = runBlocking {
        val db = openDesktopDatabase(File(root, "numbers.db"))
        try {
            val sale = shop.transactions!!.single()
            listOf(Long.MAX_VALUE, Long.MIN_VALUE, 1L shl 60).forEach { id ->
                assertFailsWith<BackupException.Corrupted>("sale $id") { BackupLedger(db, "fixture").restore(shop.copy(transactions = listOf(sale.copy(id = id)))) }
                assertFailsWith<BackupException.Corrupted>("customer $id") { BackupLedger(db, "fixture").restore(shop.copy(customers = shop.customers!! + CustomerEntity(id = id, name = "", createdAt = 0))) }
            }
            // Even numbers as large as the time in milliseconds stay possible.
            BackupLedger(db, "fixture").restore(shop.copy(transactions = listOf(sale.copy(id = 1_770_000_000_000))))
            assertEquals(1_770_000_000_001, db.transactionDao().insertTransaction(sale.copy(id = 0)))
        } finally { db.close() }
    }

    @Test fun anInfiniteAmountIsRefusedAndTheShopStaysAsItIs() = runBlocking {
        val db = openDesktopDatabase(File(root, "shop.db"))
        try {
            BackupLedger(db, "fixture").restore(shop)
            listOf("1e999", "-1e999", "NaN", "1e308", "-1e308").forEach { amount ->
                val file = zip(Gson().toJson(shop).replace("\"amount\":5.0", "\"amount\":$amount"))
                assertFailsWith<BackupException.Corrupted>(amount) { BackupLedger(db, "fixture").restore(BackupArchive.open(file, null)) }
            }
            assertFailsWith<BackupException.Corrupted> {
                BackupLedger(db, "fixture").restore(shop.copy(cashBoxes = listOf(CashBoxEntity(id = "1", paymentMethodId = 1, paymentMethodName = "", currentBalance = Double.NaN))))
            }
            assertEquals(5.0, db.transactionDao().getAllOnce().single().amount)
        } finally { db.close() }
    }

    @Test fun aNameThatIsNotKnownHereDoesNotCloseThePage() {
        assertEquals(PaymentType.OTHER, PaymentMethodEntity(1, "", "?").toDomain().type)
        StockMovementEntity("", "", "", "", "", "?", 1.0, 1.0, 2.0, null, "", "", 0, "?").toDomain().let {
            assertEquals(MovementType.INVENTORY_ADJUST to SyncStatus.PENDING, it.movementType to it.syncStatus)
        }
        assertEquals(SyncStatus.PENDING, ProductEntity("", null, "", "", null, "", 0, 0, "?").toDomain().syncStatus)
        ProductUnitEntity("", "", "?", "", 1.0, 1.0, 1.0, null, 1.0, true, "?", 0, 0, "?").toDomain().let {
            assertEquals(Triple(UnitType.PIECE, WeightUnit.KG, SyncStatus.PENDING), Triple(it.unitType, it.weightUnit, it.syncStatus))
        }
        ReturnInvoiceEntity("", 1, "", "?", 1.0, "", 0, "?").toDomain().let { assertEquals(ReturnType.PARTIAL to SyncStatus.PENDING, it.returnType to it.syncStatus) }
        assertEquals(SyncStatus.PENDING, InvoiceItemEntity("", 1, "", "", "", "", 1.0, 1.0, 1.0, "", "?").toDomain().syncStatus)
        InventorySessionEntity("", "", "?", 0, null, 0, "?").toDomain().let { assertEquals(InventoryStatus.FINISHED to SyncStatus.PENDING, it.status to it.syncStatus) }
        // Every name that is known keeps its meaning.
        MovementType.entries.forEach { assertEquals(it, StockMovementEntity("", "", "", "", "", it.name, 1.0, 1.0, 2.0, null, "", "", 0, "SYNCED").toDomain().movementType) }
        PaymentType.entries.forEach { assertEquals(it, PaymentMethodEntity(1, "", it.name).toDomain().type) }
        UnitType.entries.forEach { assertEquals(it, ProductUnitEntity("", "", it.name, "", 1.0, 1.0, 1.0, null, 1.0, true, "OZ", 0, 0, "SYNCED").toDomain().unitType) }
    }
}
