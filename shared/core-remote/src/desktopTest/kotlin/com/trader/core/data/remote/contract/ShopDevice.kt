package com.trader.core.data.remote.contract

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import com.trader.core.sync.SendingOrder
import com.trader.core.data.repository.ActivationRepositoryImpl
import androidx.room.useWriterConnection
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.ProductFirestoreService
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
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.SaleActions
import com.trader.core.domain.repository.TransactionRepository
import com.trader.core.sync.SyncCoordinator
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.di.sellerDataModule
import com.trader.salesmanager.sales.outbox.FirebaseOutboxTransport
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import com.trader.salesmanager.sales.outbox.OutboxTransport
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** One device of the account [code] with the application's own data layer, against the emulators. */
class ShopDevice(private val root: File, private val name: String, private val code: String, val connection: Connection = Emulator.first, private val start: Int = 0) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = MutableStateFlow(true)
    val database = openDesktopDatabase(File(root, "$name-$start.db"))
    val graph = koinApplication { allowOverride(true); modules(sellerDataModule, module {
        single<AppDatabase> { database }
        single<DataStore<Preferences>> { createDesktopDataStore(File(root, "$name.preferences_pb"), scope) }
        single<MerchantDataGate> { MerchantDataGate.SingleDatabase }
        single<ConnectivityStatus> { object : ConnectivityStatus { override val isOnlineFlow = MutableStateFlow(true) } }
        single { FirebaseSyncService(connection.database) }
        single { ProductFirestoreService(connection.firestore) }
        single<OutboxTransport> { FirebaseOutboxTransport(connection.firestore, connection.database) }
        single<ActivationRepository> {
            val signedIn = ActivationRepositoryImpl(get<DataStore<Preferences>>(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), outboxDatabase = get(), dataGate = get())
            object : ActivationRepository by signedIn {
                override suspend fun getMerchantCode() = if (running.value) signedIn.getMerchantCode() else ""
                override fun observeMerchantCode() = combine(signedIn.observeMerchantCode(), running) { code, runs -> if (runs) code else "" }.distinctUntilChanged()
            }
        }
    }) }.koin

    suspend fun signIn() {
        graph.get<ActivationRepository>().saveActivationStatus(true, code)
        start()
    }

    private fun start() {
        graph.get<ProductRepository>(); graph.get<CustomerRepository>(); graph.get<TransactionRepository>(); graph.get<CashBoxRepository>()
        graph.get<InvoiceItemRepository>(); graph.get<ReturnRepository>(); graph.get<PaymentMethodRepository>()
        graph.get<SyncCoordinator>().start()
    }

    suspend fun addTea() = graph.get<ProductRepository>().saveProduct(Product(name = "شاي", category = "", merchantId = ""),
        listOf(ProductUnit(id = "tea", productId = "", unitType = UnitType.PIECE, unitLabel = "علبة", price = 10.0, costPrice = 6.0, quantityInStock = 100.0, isDefault = true)), emptySet())

    suspend fun tea(quantity: Double, line: String) = InvoiceItem(id = line, transactionId = 0, productId = database.productDao().getAllWithUnitsOnce().single().product.id, productName = "شاي",
        unitId = "tea", unitLabel = "علبة", quantity = quantity, pricePerUnit = 10.0, totalPrice = quantity * 10, merchantId = code)

    suspend fun sell(op: String, quantity: Double, paid: Boolean = true, customer: Long = -1) = graph.get<SaleActions>().create(op, code,
        Transaction(customerId = customer, amount = quantity * 10, isPaid = paid, paymentMethodId = if (paid) 1 else null, date = 1_000), listOf(tea(quantity, "line-$op")))

    suspend fun send() { graph.get<OutboxDispatcher>().drain(code) }
    /** What the application does when the connection returns. */
    suspend fun sendNow() = graph.get<OutboxDispatcher>().hurry(code)
    suspend fun close() { scope.coroutineContext.job.cancelAndJoin(); graph.close(); database.close() }

    /** Nothing works for the merchant any more. What is being sent is given up if [whileSending], and can still arrive. */
    suspend fun stop(whileSending: Boolean = true) {
        if (whileSending) running.value = false
        graph.get<SendingOrder>().alone { running.value = false }
        scope.coroutineContext.job.cancelAndJoin()
    }

    /** What was written to the disk of the device is all that is left. The old database stays open: its last readers cannot be waited for. */
    suspend fun restart(whileSending: Boolean): ShopDevice {
        stop(whileSending)
        database.useWriterConnection { it.usePrepared("VACUUM INTO '${File(root, "$name-${start + 1}.db").path}'") { copy -> copy.step() } }
        return ShopDevice(root, name, code, connection, start + 1).also { it.start() }
    }

    /** Everything a merchant can see, without the marks of the synchronization. */
    suspend fun shop(): Map<String, Set<String>> = mapOf(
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

    suspend fun waiting() = database.saleOutboxDao().all().filter { it.state != "ACKNOWLEDGED" }.map { "${it.eventType} ${it.state} ${it.lastError}" } +
        database.customerDao().getAllOnce().filter { it.id != -1L && it.syncStatus != "SYNCED" }.map { "customer ${it.id}" } +
        database.transactionDao().getWaitingOnce().map { "sale ${it.id} ${it.syncStatus}" } +
        database.cashBoxDao().getPending().map { "box ${it.id}" } + database.cashBoxMovementDao().getPending().map { "box movement ${it.id}" } +
        database.stockMovementDao().getPending().map { "stock movement ${it.id}" } +
        database.productDao().getPendingProducts().map { "product ${it.id}" } + database.productDao().getPendingUnits().map { "unit ${it.id}" }

    override fun toString() = name
}

/** After an outage the SDK pauses before it tries again: up to 30 seconds for the database and 60 for Firestore, longer after each failure. */
suspend fun until(what: String, seconds: Int = 75, done: suspend () -> String?) {
    var left: String? = null
    repeat(seconds * 5) { left = done() ?: return; delay(200) }
    error("$what: $left")
}
