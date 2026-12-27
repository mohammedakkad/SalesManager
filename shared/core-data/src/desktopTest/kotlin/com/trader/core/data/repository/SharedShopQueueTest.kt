package com.trader.core.data.repository

import com.trader.core.util.format.AppNumberFormat
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.CashBoxEntity
import com.trader.core.data.local.entity.CustomerEntity
import com.trader.core.data.local.entity.ProductEntity
import com.trader.core.data.local.entity.ProductUnitEntity
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.Transaction
import com.trader.core.sync.GlobalSyncState
import com.trader.core.sync.SyncStatusObserver
import com.trader.core.sync.UnsyncedItemType
import com.trader.salesmanager.sales.SaleCommands
import com.trader.salesmanager.sales.SaleNumbers
import com.trader.salesmanager.sales.outbox.ConditionalProtocol
import com.trader.salesmanager.sales.outbox.Corrections
import com.trader.salesmanager.sales.outbox.DrainResult
import com.trader.salesmanager.sales.outbox.Installation
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import com.trader.salesmanager.sales.outbox.RemoteDelivery
import com.trader.salesmanager.ui.settings.backup.BackupLedger
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/** What the queue of a device does with the answers a shop with several devices gets. The server is a function here. */
class SharedShopQueueTest {
    private val root = createTempDirectory("shared-queue").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = openDesktopDatabase(File(root, "shop.db"))
    private val store = createDesktopDataStore(File(root, "s.preferences_pb"), scope)
    private val numbers = SaleNumbers(db, store)
    private val corrections = Corrections(db, store)
    private val commands = SaleCommands(db, numbers = numbers, corrections = corrections)
    private val sent = mutableListOf<SaleOutboxEntity>()
    private var now = 1_000L
    private var answer: (SaleOutboxEntity) -> RemoteDelivery = { taken }
    private val taken = RemoteDelivery.Applied("ok", emptyMap())
    private val dispatcher = OutboxDispatcher(db, { event -> sent += event; answer(event) }, MutableStateFlow("A"), { "A" }, clock = { now }, numbers = numbers, corrections = corrections)

    @BeforeTest fun shop() = runBlocking {
        db.customerDao().upsertCustomer(CustomerEntity(id = -1, name = "زائر", phone = "", createdAt = 0, syncStatus = "SYNCED"))
        db.productDao().insertProduct(ProductEntity("p", null, "شاي", "", null, "A", 1, 1, "SYNCED"))
        db.productDao().insertUnits(listOf(ProductUnitEntity(id = "tea", productId = "p", unitType = "PIECE", unitLabel = "علبة", price = 10.0, costPrice = 6.0,
            quantityInStock = 100.0, itemsPerCarton = null, lowStockThreshold = 2.0, isDefault = true, createdAt = 1, updatedAt = 1, syncStatus = "SYNCED")))
        db.cashBoxDao().upsert(CashBoxEntity("1", 1, "نقد", currentBalance = 500.0, merchantId = "A", updatedAt = 1, syncStatus = "SYNCED"))
    }

    @AfterTest fun close() = runBlocking { scope.coroutineContext.job.cancelAndJoin(); db.close(); root.deleteRecursively(); Unit }

    private fun line(id: String, quantity: Double) = InvoiceItem(id = id, transactionId = 0, productId = "p", productName = "شاي", unitId = "tea", unitLabel = "علبة",
        quantity = quantity, pricePerUnit = 10.0, totalPrice = quantity * 10, merchantId = "A")
    private suspend fun sell(name: String, quantity: Double = 3.0) =
        commands.create(name, "A", Transaction(customerId = -1, amount = quantity * 10, isPaid = true, paymentMethodId = 1, date = 1_000), listOf(line("line-$name", quantity)))
    private suspend fun sale(id: Long) = db.transactionDao().getTransactionById(id)!!.toDomain()
    private suspend fun stock() = db.productDao().getUnit("tea")!!.quantityInStock
    private suspend fun money() = db.cashBoxDao().getById("1")!!.currentBalance
    private fun observer() = SyncStatusObserver(db.transactionDao(), db.cashBoxDao(), db.cashBoxMovementDao(), db.stockMovementDao(), db.invoiceItemDao(), db.saleOutboxDao())

    @Test fun aDeviceKeepsItsNameAndNoOtherHasIt() = runBlocking {
        val name = List(8) { async(Dispatchers.IO) { Installation(store).id() } }.awaitAll().toSet().single()
        assertEquals(name, Installation(store).id())
        assertTrue(name != Installation(createDesktopDataStore(File(root, "other.preferences_pb"), scope)).id())
        assertTrue(name.none { it in ".$#[]/" }, "The server does not take $name as a name")
    }

    @Test fun aChangeThatGaveWayIsTakenBackAndTheMerchantIsTold() = runBlocking {
        val id = sell("a"); dispatcher.drain("A")
        commands.edit("b", "A", sale(id), sale(id).copy(amount = 50.0), listOf(line("line-b", 5.0)))
        assertEquals(listOf(95.0, 550.0), listOf(stock(), money()))
        answer = { RemoteDelivery.Superseded("CHANGED") }
        assertEquals(DrainResult.DONE, dispatcher.drain("A"))
        assertEquals(listOf(97.0, 530.0), listOf(stock(), money()))
        assertEquals(1, db.cashBoxMovementDao().getAllOnce().size)
        val shown = observer().unsyncedItems.first().single()
        assertEquals("عملية #$id", shown.label)
        assertEquals("لم يُحفظ تعديلك (${AppNumberFormat.number(50.0, "%.2f")}): غيّر جهاز آخر هذه العملية قبلك", shown.note)
        assertTrue(observer().globalSyncState.first() is GlobalSyncState.Failed)

        // It holds nothing up, and it goes once the merchant has seen it.
        answer = { taken }
        sell("c"); dispatcher.drain("A")
        assertEquals(0, db.saleOutboxDao().observeOutstanding().first())
        observer().markReviewed()
        assertEquals(emptyList(), observer().unsyncedItems.first())
        assertEquals(GlobalSyncState.AllSynced, observer().globalSyncState.first())
    }

    @Test fun nothingOfASaleWaitsOnceItsLastChangeGaveWay() = runBlocking {
        val id = sell("a")
        commands.edit("b", "A", sale(id), sale(id).copy(amount = 25.0), null)
        sell("c")
        answer = { when (it.eventType to it.aggregateId) { "CREATE" to id -> taken; "EDIT" to id -> RemoteDelivery.Superseded("CHANGED"); else -> error("no connection") } }
        dispatcher.drain("A")
        assertEquals(1, db.saleOutboxDao().observeOutstanding().first())
        assertEquals("SYNCED", db.transactionDao().getTransactionById(id)!!.syncStatus)
        assertEquals(setOf("SYNCED"), db.invoiceItemDao().getForTransactionOnce(id).map { it.syncStatus }.toSet())
        assertEquals(setOf("SYNCED"), db.stockMovementDao().forTransactionOnce(id).map { it.syncStatus }.toSet())
        assertEquals(setOf("SYNCED"), db.cashBoxMovementDao().forTransactionOnce(id).map { it.syncStatus }.toSet())
    }

    @Test fun bothRemovedTheSameSaleAndNobodyIsBothered() = runBlocking {
        val id = sell("a"); dispatcher.drain("A")
        commands.delete("b", "A", sale(id))
        answer = { RemoteDelivery.Superseded("") }
        dispatcher.drain("A")
        // The other device put the goods back, and that arrives with its products and boxes.
        assertEquals(listOf(97.0, 530.0), listOf(stock(), money()))
        assertEquals(emptyList(), observer().unsyncedItems.first())
    }

    @Test fun aNumberOfAnotherDeviceIsReplacedInEveryRow() = runBlocking {
        val first = sell("a")
        commands.edit("b", "A", sale(first), sale(first).copy(note = "later"), null)
        val second = sell("c")
        assertEquals(listOf(1L, 2L), listOf(first, second))
        answer = { if (it.aggregateId == 1L) RemoteDelivery.NumberTaken else taken }
        assertEquals(DrainResult.DONE, dispatcher.drain("A"))
        val new = sent.last { it.eventType == "CREATE" && it.aggregateId > 2 }.aggregateId
        assertTrue(new > SaleNumbers.SIZE)
        assertEquals(setOf(2L, new), db.transactionDao().getAllOnce().map { it.id }.toSet())
        assertEquals("later", sale(new).note)
        assertEquals(setOf(2L, new), db.invoiceItemDao().getAllOnce().map { it.transactionId }.toSet())
        assertEquals(setOf<Long?>(2L, new), db.cashBoxMovementDao().getAllOnce().map { it.relatedTransactionId }.toSet())
        assertEquals(setOf<Long?>(2L, new), db.stockMovementDao().getAllOnce().map { it.relatedTransactionId }.toSet())
        // The same request again still finds its sale, and the next sale counts on in the new range.
        assertEquals(new, sell("a"))
        assertEquals(new + 1, sell("d"))
        assertEquals(94.0 - 3.0, stock())
        sent.filter { it.aggregateId == new }.forEach { assertTrue("\"transactions/$new\"" in it.payload && "\"transactions/1\"" !in it.payload) }
    }

    @Test fun whatAnEarlierVersionQueuedIsSentAsADifference() = runBlocking {
        sell("a")
        val event = db.saleOutboxDao().all().single()
        db.saleOutboxDao().deleteAll()
        val payload = ConditionalProtocol.parse(event.payload)
        db.saleOutboxDao().insert(event.copy(payloadVersion = 1, payload = com.google.gson.Gson().toJson(payload.copy(version = 1)), state = "CONFLICTING", lastError = "FIRESTORE_PREIMAGE"))
        assertEquals(DrainResult.DONE, OutboxDispatcher(db, { sent += it; taken }, MutableStateFlow("A"), { "A" }, clock = { now }, numbers = numbers, corrections = Corrections(db)).drain("A"))
        assertEquals(listOf(ConditionalProtocol.SHARED), sent.map { it.payloadVersion })
        assertEquals(0, db.saleOutboxDao().observeOutstanding().first())
    }

    @Test fun aLongPauseEndsWhenTheConnectionReturns() = runBlocking {
        sell("a")
        answer = { error("offline") }
        repeat(9) { dispatcher.hurry("A") }
        answer = { taken }
        assertEquals(DrainResult.RETRY, dispatcher.drain("A"))
        assertEquals(1, db.saleOutboxDao().observeOutstanding().first())
        assertEquals(DrainResult.DONE, dispatcher.hurry("A"))
        assertEquals(0, db.saleOutboxDao().observeOutstanding().first())
    }

    @Test fun aBackupFromBeforeTheSaleGotItsNewNumberIsAccepted() = runBlocking {
        sell("a")
        val ledger = BackupLedger(db, "A")
        val backup = ledger.collect()
        answer = { if (it.aggregateId == 1L) RemoteDelivery.NumberTaken else taken }
        dispatcher.drain("A")
        assertNull(db.transactionDao().getTransactionById(1))
        ledger.restore(backup)
        assertEquals(30.0, sale(1).amount)
        dispatcher.drain("A")
        assertNotEquals(1L, db.transactionDao().getAllOnce().single().id)
        assertEquals(listOf(97.0, 530.0), listOf(stock(), money()))
    }

    @Test fun aBackupDoesNotTryAgainWhatGaveWay() = runBlocking {
        val id = sell("a"); dispatcher.drain("A")
        commands.edit("b", "A", sale(id), sale(id).copy(amount = 50.0), listOf(line("line-b", 5.0)))
        answer = { if (it.eventType == "EDIT") RemoteDelivery.Superseded("CHANGED") else taken }
        dispatcher.drain("A")
        val ledger = BackupLedger(db, "A")
        ledger.restore(ledger.collect())
        dispatcher.drain("A")
        assertEquals(listOf(97.0, 530.0), listOf(stock(), money()))
    }

    @Test fun aCountIsShownAsACorrectionAndDoesNotStandInTheWayOfABackup() = runBlocking {
        val ledger = BackupLedger(db, "A")
        val backup = ledger.collect()
        val before = db.productDao().getUnit("tea")!!
        corrections.together("A") {
            db.productDao().receiveQuantity("tea", 80.0, "PENDING")
            corrections.stock("A", before, null)
        }
        assertEquals("مزامنة تصحيح يدوي" to UnsyncedItemType.STOCK_MOVEMENT, observer().unsyncedItems.first().single().let { it.label to it.type })
        dispatcher.drain("A")
        assertEquals(ConditionalProtocol.CORRECTION, sent.single().eventType)
        assertTrue(sent.single().aggregateId < 0)
        ledger.restore(backup)
        assertEquals(100.0, stock())
    }
}
