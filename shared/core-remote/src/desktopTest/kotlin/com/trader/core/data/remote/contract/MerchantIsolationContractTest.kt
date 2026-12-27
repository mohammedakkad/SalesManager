package com.trader.core.data.remote.contract

import com.google.gson.Gson
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.repository.ActivationMerchantContext
import com.trader.core.data.repository.CustomerRepositoryImpl
import com.trader.core.data.repository.EmployeeRepositoryImpl
import com.trader.core.data.repository.InventoryRepositoryImpl
import com.trader.core.data.repository.RemoteWriteJournal
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Employee
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.StockRepository
import com.trader.salesmanager.sales.outbox.DispatchResult
import com.trader.salesmanager.sales.outbox.FirebaseOutboxTransport
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import com.trader.salesmanager.sales.outbox.RemoteChange
import com.trader.salesmanager.sales.outbox.SaleLocalState
import com.trader.salesmanager.sales.outbox.SalePayload
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * The desktop counterpart of salesmanager's MerchantIsolationTest: merchant A, then merchant C, in one process
 * on one database, with the shared repositories and the emulators. That test's two view-model scenarios
 * (session management, automatic deactivation) wait until the view models are shared (K5).
 */
class MerchantIsolationContractTest {
    private val root = createTempDirectory("firebase-isolation").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val code = MutableStateFlow("")
    private val activation = mockk<ActivationRepository> {
        every { observeMerchantCode() } returns code
        coEvery { getMerchantCode() } answers { code.value }
    }
    private val merchant = ActivationMerchantContext(activation)
    private lateinit var database: AppDatabase

    @BeforeTest fun setUp() {
        Emulator.startSdk(File(root, "sdk"))
        Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
        Emulator.reset()
        database = openDesktopDatabase(File(root, "shop.db"))
    }

    @AfterTest fun cleanUp() { scope.cancel(); database.close() }

    private fun contract(block: suspend () -> Unit) = runBlocking { withTimeout(120_000) { block() } }
    private fun employees() = EmployeeRepositoryImpl(database.employeeDao(), merchant, FirebaseSyncService(), activation)

    @Test fun employeesAreWrittenAndReadUnderTheMerchantActiveAtTheTime() = contract {
        val repository = employees() // resolved while signed out, as at application start
        code.value = "CODE-A"
        repository.addOrUpdate(Employee(id = "a", name = "a-cashier", pinCode = "1111"))
        eventually { "a-cashier" in Emulator.rtdb("merchants/CODE-A") }
        code.value = "CODE-C"
        repository.addOrUpdate(Employee(id = "c", name = "c-cashier", pinCode = "2222"))
        eventually { "c-cashier" in Emulator.rtdb("merchants/CODE-C") }

        assertEquals(listOf("c-cashier"), repository.observeEmployees().first().map { it.name })
        assertTrue("c-cashier" !in Emulator.rtdb("merchants/CODE-A"))
        assertTrue("a-cashier" !in Emulator.rtdb("merchants/CODE-C"))
    }

    @Test fun inventorySessionsStartUnderTheNewMerchant() = contract {
        val repository = InventoryRepositoryImpl(
            database.inventoryDao(), database.productDao(), mockk<StockRepository>(relaxed = true), merchant, database)
        code.value = "CODE-A"
        repository.startNewSession(merchant.currentCode())
        code.value = "CODE-C"
        repository.startNewSession(merchant.currentCode())
        assertEquals(listOf("CODE-A", "CODE-C"), database.inventoryDao().getAllSessionsOnce().map { it.merchantId }.sorted())
    }

    @Test fun aPendingSaleOfOneMerchantIsNeitherSentUnderAnotherNorLost() = contract {
        database.saleOutboxDao().insert(event("event-a", "CODE-A", 1))
        database.saleOutboxDao().insert(event("event-c", "CODE-C", 2))
        code.value = "CODE-C"
        val dispatcher = OutboxDispatcher(database, FirebaseOutboxTransport(), code, { code.value })

        assertEquals(DispatchResult.ACKNOWLEDGED, dispatcher.once("CODE-C"))

        assertEquals("PENDING", database.saleOutboxDao().get("event-a")!!.state)
        assertEquals("2", Emulator.rtdb("merchants/CODE-C/transactions/2/amount"))
        assertEquals("null", Emulator.rtdb("merchants/CODE-A/transactions"))
        assertEquals("null", Emulator.rtdb("merchants/CODE-C/transactions/1"))
    }

    @Test fun anUnconfirmedCustomerIsNotCopiedToTheNextMerchant() = contract {
        val journal = RemoteWriteJournal(createDesktopDataStore(File(root, "journal.preferences_pb"), scope))
        fun customers(run: CoroutineScope) = CustomerRepositoryImpl(
            database.customerDao(), database.transactionDao(), FirebaseSyncService(), activation, run, journal)
        code.value = "CODE-A"
        val first = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        Emulator.rtdbRelay.cut()
        val id = customers(first).insertCustomer(Customer(name = "only-a", phone = ""))
        withTimeout(10_000) { while (journal.pending("CODE-A", "customer").isEmpty()) delay(50) }
        first.cancel()

        code.value = "CODE-C"
        customers(scope)
        Emulator.rtdbRelay.restore()
        delay(5_000)

        assertTrue("only-a" !in Emulator.rtdb("merchants/CODE-C"))
        assertEquals(1, journal.pending("CODE-A", "customer").size, "the write for merchant A stays queued ($id)")
    }

    private fun event(id: String, owner: String, transaction: Long) = SaleOutboxEntity(
        eventId = id, operationId = id, merchantId = owner, aggregateId = transaction, aggregateRevision = 1,
        eventType = "CREATE", payloadVersion = 1, createdAt = 1, updatedAt = 1,
        payload = Gson().toJson(SalePayload(
            changes = listOf(RemoteChange("RTDB", "transactions/$transaction", null, mapOf("amount" to transaction.toDouble()))),
            local = SaleLocalState(null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
        )),
    )
}
