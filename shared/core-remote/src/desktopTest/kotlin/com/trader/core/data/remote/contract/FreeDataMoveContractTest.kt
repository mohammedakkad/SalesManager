package com.trader.core.data.remote.contract

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.DESKTOP_DB_FILE
import com.trader.core.data.local.db.DesktopMerchantGate
import com.trader.core.data.local.db.FreeDatabase
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.data.repository.FreeDataMoveImpl
import com.trader.core.domain.free.FreeDataMove
import com.trader.core.domain.free.FreeMove
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.ReturnInvoice
import com.trader.core.domain.model.ReturnItem
import com.trader.core.domain.model.ReturnType
import com.trader.core.domain.model.SyncStatus
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.model.UnitType
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.SaleActions
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.di.sellerDataModule
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** From free use to an account, with the application's own data layer, database files and restarts. */
class FreeDataMoveContractTest {
    private val root = createTempDirectory("firebase-free-move").toFile()

    /** One device. Each [run] is one run of the application: its database is chosen at the start. */
    private class Device(private val directory: File) {
        fun <T> run(block: suspend Koin.() -> T): T {
            // With the settings end the listeners of this run: all of them follow the signed-in code.
            val settings = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val gate = DesktopMerchantGate(directory) {}
            val database = openDesktopDatabase(gate.databaseFile)
            val graph = koinApplication {
                modules(sellerDataModule, module {
                    single<AppDatabase> { database }
                    single<DataStore<Preferences>> { createDesktopDataStore(File(directory, "settings.preferences_pb"), settings) }
                    single<MerchantDataGate> { gate }
                    single<FreeDatabase> { gate }
                    single<ConnectivityStatus> { object : ConnectivityStatus { override val isOnlineFlow = flowOf(true) } }
                })
            }.koin
            return runBlocking {
                try { withTimeout(120_000) { graph.block() } }
                finally { settings.coroutineContext.job.cancelAndJoin(); graph.close(); database.close() }
            }
        }
    }

    private val phone = Device(File(root, "phone"))
    private val computer = Device(File(root, "computer"))

    @BeforeTest fun setUp() {
        Emulator.startSdk(File(root, "sdk"))
        Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
        Emulator.reset()
        phone.run { get<MerchantDataGate>().select(FreeUse.MERCHANT) }
        phone.run {
            get<ActivationRepository>().registerFree()
            get<CashBoxRepository>().getAllBoxes().first { boxes -> boxes.size == 3 && boxes.all { it.merchantId == FreeUse.MERCHANT } }
            writeInFreeUse()
        }
    }

    /** A product, a paid sale of three, one of them returned, and a debt of a customer. */
    private suspend fun Koin.writeInFreeUse() {
        val product = get<ProductRepository>().saveProduct(
            Product(name = "شاي", category = "", merchantId = ""),
            listOf(ProductUnit(id = "tea-piece", productId = "", unitType = UnitType.PIECE, unitLabel = "علبة", price = 10.0, costPrice = 6.0, quantityInStock = 20.0, isDefault = true)),
            emptySet(),
        )
        val customer = get<CustomerRepository>().insertCustomer(Customer(name = "سامر", phone = "0599"))
        val line = InvoiceItem(id = "line-1", transactionId = 0, productId = product, productName = "شاي", unitId = "tea-piece", unitLabel = "علبة",
            quantity = 3.0, pricePerUnit = 10.0, totalPrice = 30.0, merchantId = FreeUse.MERCHANT)
        val paid = get<SaleActions>().create("sale-1", FreeUse.MERCHANT, Transaction(customerId = -1, amount = 30.0, isPaid = true, paymentMethodId = 1, date = 1_000), listOf(line))
        get<SaleActions>().create("sale-2", FreeUse.MERCHANT, Transaction(customerId = customer, amount = 75.0, isPaid = false, date = 2_000), emptyList())
        get<ReturnRepository>().processReturn(
            ReturnInvoice(id = "return-1", originalTransactionId = paid, merchantId = FreeUse.MERCHANT, returnType = ReturnType.PARTIAL, totalRefund = 10.0),
            listOf(ReturnItem(id = "return-line-1", returnInvoiceId = "return-1", productId = product, productName = "شاي", unitId = "tea-piece", unitLabel = "علبة",
                originalQuantity = 3.0, returnedQuantity = 1.0, pricePerUnit = 10.0, totalRefund = 10.0)),
        )
    }

    private fun Device.enter(code: String): FreeMove {
        run { get<MerchantDataGate>().select(code) }
        return run {
            val move = get<FreeDataMove>().moveInto(code)
            get<ActivationRepository>().saveActivationStatus(true, code)
            move
        }
    }

    /** Everything that matters of the sales, the stock, the customers and the money. */
    private suspend fun Koin.summary(): List<String> {
        val database = get<AppDatabase>()
        return database.transactionDao().getAllOnce().sortedBy { it.id }.map { "sale ${it.id} ${it.customerId} ${it.amount} of ${it.originalAmount} ${it.returnStatus} ${it.isPaid} ${it.date} ${it.hasItems}" } +
            database.customerDao().getAllOnce().filter { it.id != -1L }.map { "customer ${it.id} ${it.name} ${it.phone}" } +
            database.productDao().getAllWithUnitsOnce().flatMap { row -> row.units.map { "product ${row.product.name} ${it.id} ${it.quantityInStock} ${it.price} ${it.costPrice}" } } +
            database.invoiceItemDao().getAllOnce().map { "line ${it.id} ${it.transactionId} ${it.quantity} ${it.totalPrice}" } +
            database.returnDao().getAllInvoicesOnce().map { "return ${it.id} ${it.originalTransactionId} ${it.totalRefund}" } +
            database.returnDao().getAllItemsOnce().map { "returned ${it.id} ${it.returnedQuantity}" } +
            database.cashBoxDao().getAllOnce().sortedBy { it.id }.map { "box ${it.id} ${it.currentBalance}" } +
            database.cashBoxMovementDao().getAllOnce().sortedBy { it.id }.map { "cash ${it.id} ${it.amountDelta} ${it.balanceAfter}" }
    }

    @Test fun theDataMovesIntoAnEmptyAccountAndOnToAnotherDevice() {
        val before = phone.run { summary() }
        assertTrue("sale 1 -1 20.0 of 30.0 PARTIALLY_RETURNED true 1000 true" in before, before.toString())

        assertEquals(FreeMove.Moved(sales = 2, customers = 1, products = 1), phone.enter("CODE-C"))
        phone.run {
            assertEquals(before, summary())
            assertTrue(get<AppDatabase>().transactionDao().getAllOnce().all { it.syncStatus == SyncStatus.SYNCED.name })
        }
        computer.run { get<MerchantDataGate>().select("CODE-C") }
        computer.run {
            get<ActivationRepository>().saveActivationStatus(true, "CODE-C")
            assertEquals(before, summary())
        }

        // Business goes on: a sale that was moved is changed, and the server takes the change.
        phone.run {
            val sale = get<AppDatabase>().transactionDao().getTransactionById(2)!!.toDomain()
            get<SaleActions>().edit("edit-2", "CODE-C", sale, sale.copy(isPaid = true, paymentMethodId = 1, paidAt = 3_000), null)
            get<OutboxDispatcher>().drain("CODE-C")
            assertEquals(listOf("ACKNOWLEDGED"), get<AppDatabase>().saleOutboxDao().all().map { it.state })
        }
        assertTrue("\"isPaid\":true" in Emulator.rtdb("merchants/CODE-C/transactions/2"))
        assertTrue("\"currentBalance\":95" in Emulator.rtdb("merchants/CODE-C/cash_boxes/1"))
    }

    @Test fun anAccountWithDataIsLeftAsItIs() {
        val server = Emulator.rtdb("merchants/CODE-A")
        assertEquals(FreeMove.Kept, phone.enter("CODE-A"))
        assertEquals(server, Emulator.rtdb("merchants/CODE-A"))
        phone.run {
            assertEquals(listOf("Ali"), get<AppDatabase>().customerDao().getAllOnce().filter { it.id != -1L }.map { it.name })
            assertTrue(get<AppDatabase>().transactionDao().getAllOnce().isEmpty())
        }
        // The next account did not follow free use, so it is not asked at all.
        assertEquals(FreeMove.Nothing, phone.enter("CODE-C"))
        assertEquals("null", Emulator.rtdb("merchants/CODE-C/transactions"))
    }

    @Test fun aLostConnectionSignsNothingInAndTheMoveIsRepeated() {
        phone.run { get<MerchantDataGate>().select("CODE-C") }
        Emulator.firestoreRelay.cut(); Emulator.rtdbRelay.cut()
        phone.run {
            assertFails { get<FreeDataMove>().moveInto("CODE-C") }
            assertTrue(get<AppDatabase>().transactionDao().getAllOnce().isEmpty())
        }
        Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
        assertEquals(FreeMove.Moved(2, 1, 1), phone.enter("CODE-C"))
        // Free use can be opened again; what moved once does not move into another account.
        phone.run { get<MerchantDataGate>().select(FreeUse.MERCHANT) }
        phone.run { get<ActivationRepository>().registerFree(); assertEquals(2, summary().count { it.startsWith("sale") }) }
        Emulator.rtdbPut("activation_codes/CODE-D", """{"status":"ACTIVE"}""")
        assertEquals(FreeMove.Nothing, phone.enter("CODE-D"))
        assertEquals("null", Emulator.rtdb("merchants/CODE-D/transactions"))
    }

    @Test fun aMoveWhoseAnswerWasLostIsFinished() {
        assertEquals(FreeMove.Moved(2, 1, 1), phone.enter("CODE-C"))
        val server = Emulator.rtdb("merchants/CODE-C/transactions")
        // The server has everything, but the application ended before any of it was stored here.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val account = openDesktopDatabase(File(root, "again.db"))
        val store = createDesktopDataStore(File(root, "again.preferences_pb"), scope)
        val move = FreeDataMoveImpl(account, { openDesktopDatabase(File(root, "phone/$DESKTOP_DB_FILE")) }, FirebaseSyncService(), ProductFirestoreService(), store)
        runBlocking {
            store.edit { it[stringPreferencesKey("free_moving_to")] = "CODE-C" }
            assertEquals(FreeMove.Moved(2, 1, 1), withTimeout(60_000) { move.moveInto("CODE-C") })
            assertEquals(2, account.transactionDao().getAllOnce().size)
        }
        assertEquals(server, Emulator.rtdb("merchants/CODE-C/transactions"))
        scope.cancel()
        account.close()
    }
}
