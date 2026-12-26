package com.trader.core.data.remote.contract

import com.google.firebase.database.FirebaseDatabase
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.model.UnitType
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.InvoiceItemRepository
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.SaleActions
import com.trader.core.domain.repository.TransactionRepository
import com.trader.core.sync.SyncCoordinator
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.di.sellerDataModule
import com.trader.salesmanager.qa.shop.RandomShop
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** One account on several devices, each with the application's own data layer, against the emulators. */
class TwoDevicesContractTest {
    private val root = createTempDirectory("two-devices").toFile()
    /** An account for each test: the SDK of this process remembers what it read, and the server is emptied in between. */
    private val code = "SHOP-${shops.incrementAndGet()}"

    private inner class Device(name: String) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val database = openDesktopDatabase(File(root, "$name.db"))
        val graph = koinApplication { modules(sellerDataModule, module {
            single<AppDatabase> { database }
            single<DataStore<Preferences>> { createDesktopDataStore(File(root, "$name.preferences_pb"), scope) }
            single<MerchantDataGate> { MerchantDataGate.SingleDatabase }
            single<ConnectivityStatus> { object : ConnectivityStatus { override val isOnlineFlow = MutableStateFlow(true) } }
        }) }.koin
        suspend fun signIn() {
            graph.get<ActivationRepository>().saveActivationStatus(true, code)
            graph.get<ProductRepository>(); graph.get<CustomerRepository>(); graph.get<TransactionRepository>(); graph.get<CashBoxRepository>()
            graph.get<InvoiceItemRepository>(); graph.get<ReturnRepository>()
            graph.get<SyncCoordinator>().start()
        }
        suspend fun addTea() = graph.get<ProductRepository>().saveProduct(Product(name = "شاي", category = "", merchantId = ""),
            listOf(ProductUnit(id = "tea", productId = "", unitType = UnitType.PIECE, unitLabel = "علبة", price = 10.0, costPrice = 6.0, quantityInStock = 100.0, isDefault = true)), emptySet())
        suspend fun sell(op: String, quantity: Double, paid: Boolean = true, customer: Long = -1) = graph.get<SaleActions>().create(op, code,
            Transaction(customerId = customer, amount = quantity * 10, isPaid = paid, paymentMethodId = if (paid) 1 else null, date = 1_000),
            listOf(InvoiceItem(id = "line-$op", transactionId = 0, productId = database.productDao().getAllWithUnitsOnce().single().product.id, productName = "شاي", unitId = "tea", unitLabel = "علبة",
                quantity = quantity, pricePerUnit = 10.0, totalPrice = quantity * 10, merchantId = code)))
        suspend fun send() { graph.get<OutboxDispatcher>().drain(code) }
        suspend fun close() { scope.coroutineContext.job.cancelAndJoin(); graph.close(); database.close() }
    }

    @AfterTest fun clean() { root.deleteRecursively() }

    private fun inTime(test: suspend () -> Unit) = runBlocking { withTimeout(450_000) { test() } }

    private fun begin() {
        Emulator.startSdk(File(root, "sdk")); Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore(); Emulator.reset()
        Emulator.rtdbPut("activation_codes/$code", """{"status":"ACTIVE"}""")
    }

    /** Everything a merchant can see, without the marks of the synchronization. */
    private suspend fun Device.shop(): Map<String, Set<String>> = mapOf(
        "customers" to database.customerDao().getAllOnce().map { "${it.id} ${it.name}" },
        "sales" to database.transactionDao().getAllOnce().map { "${it.id} of ${it.customerId}: ${money(it.amount)} of ${money(it.originalAmount ?: it.amount)} ${it.isPaid} ${it.paymentMethodId} ${it.date} ${it.returnStatus} ${it.hasItems}" },
        "lines" to database.invoiceItemDao().getAllOnce().map { "${it.id} of ${it.transactionId}: ${it.unitId} ${money(it.quantity)} x ${it.pricePerUnit}" },
        "returns" to database.returnDao().getAllInvoicesOnce().map { "${it.id} of ${it.originalTransactionId}: ${money(it.totalRefund)}" },
        "products" to database.productDao().getAllWithUnitsOnce().map { it.product.name },
        "units" to database.productDao().getAllWithUnitsOnce().flatMap { it.units }.map { "${it.id}: ${money(it.quantityInStock)} at ${it.price}, cost ${it.costPrice}" },
        "stock movements" to database.stockMovementDao().getAllOnce().map { it.id },
        "boxes" to database.cashBoxDao().getAllOnce().map { "${it.paymentMethodId}: ${money(it.currentBalance)}" },
        "box movements" to database.cashBoxMovementDao().getAllOnce().map { "${it.id} ${money(it.amountDelta)}" },
    ).mapValues { it.value.toSet() }

    private fun money(value: Double) = "%.3f".format(java.util.Locale.ROOT, value)

    private suspend fun Device.waiting() = database.saleOutboxDao().all().filter { it.state != "ACKNOWLEDGED" }.map { "${it.eventType} ${it.state} ${it.lastError}" } +
        database.customerDao().getAllOnce().filter { it.id != -1L && it.syncStatus != "SYNCED" }.map { "customer ${it.id}" } +
        database.transactionDao().getWaitingOnce().map { "sale ${it.id} ${it.syncStatus}" } +
        database.cashBoxDao().getPending().map { "box ${it.id}" } + database.cashBoxMovementDao().getPending().map { "box movement ${it.id}" } +
        database.stockMovementDao().getPending().map { "stock movement ${it.id}" } +
        database.productDao().getPendingProducts().map { "product ${it.id}" } + database.productDao().getPendingUnits().map { "unit ${it.id}" }

    /** After an outage the SDK pauses before it tries again: up to 30 seconds for the database and 60 for Firestore, longer after each failure. */
    private suspend fun until(what: String, seconds: Int = 75, done: suspend () -> String?) {
        var left: String? = null
        repeat(seconds * 5) { left = done() ?: return; delay(200) }
        error("$what: $left")
    }

    /**
     * What the shop sells, changes, returns and corrects, partly without a connection, reaches the server completely:
     * the device that signs in next shows the same shop. docs/kmp/random-shop.md
     */
    private fun aShopWithAnUnreliableConnection(seed: Int) = inTime {
        begin()
        val phone = Device("phone-$seed")
        phone.signIn()
        val shop = RandomShop(phone.graph, code, seed)
        val random = Random(seed)
        repeat(ROUNDS) { round ->
            if (random.nextBoolean()) { Emulator.rtdbRelay.cut(); Emulator.firestoreRelay.cut() }
            shop.run(25)
            Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
            until("Not sent after round $round of seed $seed") { phone.send(); phone.waiting().takeIf { it.isNotEmpty() }?.toString() }
        }
        println(shop.summary())
        val next = Device("next-$seed")
        next.signIn()
        val expected = phone.shop() - "stock movements" // the list of old movements stays on the device that made them
        until("The next device differs, seed $seed") {
            val found = next.shop()
            expected.mapNotNull { (what, rows) -> found.getValue(what).let { if (it == rows) null else "$what: missing ${(rows - it).take(3)}, too many ${(it - rows).take(3)}" } }
                .takeIf { it.isNotEmpty() }?.toString()
        }
        phone.close(); next.close()
    }

    @Test fun nothingIsLostOnAnUnreliableConnection() = aShopWithAnUnreliableConnection(7)
    @Test fun nothingIsLostOnAnUnreliableConnectionWithOtherActions() = aShopWithAnUnreliableConnection(8)

    @Test fun oneSaleOfAMissingCustomerDoesNotEmptyTheNextDevice() = inTime {
        begin()
        val phone = Device("older"); phone.signIn()
        val customers = phone.graph.get<CustomerRepository>()
        val removed = customers.insertCustomer(Customer(name = "سامر", phone = "")); customers.insertCustomer(Customer(name = "ليلى", phone = ""))
        phone.addTea()
        phone.sell("credit", 3.0, paid = false, customer = removed)
        until("Not sent") { phone.send(); phone.waiting().takeIf { it.isNotEmpty() }?.toString() }
        // What an older version left behind: the customer is gone, the sale still names them.
        FirebaseDatabase.getInstance().getReference("merchants/$code/customers/$removed").removeValue().await()

        val next = Device("newer"); next.signIn()
        until("The shop did not arrive") { next.shop().let { if (it.getValue("sales").size == 1 && it.getValue("units").size == 1 && it.getValue("customers").size == 2) null else it.toString() } }
        assertEquals(-1, next.database.transactionDao().getAllOnce().single().customerId)
        until("The server still names them") { Emulator.rtdb("merchants/$code/transactions/1/customerId").takeIf { it != "-1" } }
        phone.close(); next.close()
    }

    @Test fun theComputerShowsWhatThePhoneSells() = inTime {
        begin()
        val phone = Device("selling"); val computer = Device("watching")
        phone.signIn(); phone.addTea()
        until("Not sent") { phone.waiting().takeIf { it.isNotEmpty() }?.toString() }
        computer.signIn()
        until("The product did not arrive") { if (computer.shop().getValue("units").size == 1) null else "no product" }
        phone.sell("first", 3.0, paid = false); phone.sell("second", 2.0); phone.send()
        until("The sales did not arrive") {
            val here = computer.shop(); val there = phone.shop()
            listOf("sales", "boxes", "box movements").filter { here[it] != there[it] }.takeIf { it.isNotEmpty() }?.toString()
        }
        phone.close(); computer.close()
    }

    private companion object {
        const val ROUNDS = 5
        val shops = AtomicInteger()
    }
}
