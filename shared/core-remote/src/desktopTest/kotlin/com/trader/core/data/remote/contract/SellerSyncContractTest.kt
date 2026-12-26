package com.trader.core.data.remote.contract

import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.repository.CustomerRepositoryImpl
import com.trader.core.data.repository.MerchantStatusRepositoryImpl
import com.trader.core.data.repository.RemoteWriteJournal
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.MerchantStatus
import com.trader.core.domain.model.SyncStatus
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.ActivationRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Merchant status, transaction sync and confirmed writes, on the desktop database and the emulators. */
class SellerSyncContractTest {
    private val root = createTempDirectory("firebase-sync").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sync by lazy { FirebaseSyncService() }

    @BeforeTest fun setUp() {
        Emulator.startSdk(File(root, "sdk"))
        Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
        Emulator.reset()
    }

    @AfterTest fun cleanUp() { scope.cancel() }

    private fun contract(block: suspend () -> Unit) = runBlocking { withTimeout(120_000) { block() } }

    @Test fun aStatusChangeReachesTheDevice() = contract {
        val status = MerchantStatusRepositoryImpl().observeMerchantStatus("CODE-A")
        assertEquals(MerchantStatus.ACTIVE, status.first())
        Emulator.rtdbPut("activation_codes/CODE-A/status", "\"DISABLED\"")
        status.first { it == MerchantStatus.DISABLED }
    }

    @Test fun aTransactionWrittenHereIsReadBackByAnotherDevice() = contract {
        sync.pushTransaction("CODE-A", Transaction(id = 5, customerId = 1, amount = 12.5, isPaid = true))
        assertEquals(12.5, sync.fetchAllData("CODE-A").transactions.single().amount)
        assertEquals(12.5, sync.observeTransactions("CODE-A").first { it.isNotEmpty() }.single().amount)
        Emulator.rtdbPut("merchants/CODE-A/transactions/6", """{"id":6,"customerId":1,"amount":3.25,"isPaid":false,"date":0}""")
        sync.observeTransactions("CODE-A").first { list -> list.any { it.id == 6L && it.amount == 3.25 } }
        sync.deleteTransaction("CODE-A", 5)
        assertEquals("null", Emulator.rtdb("merchants/CODE-A/transactions/5"))
    }

    @Test fun aCustomerAddedOfflineIsMarkedSyncedOnlyAfterTheServerHasIt() = contract {
        val database = openDesktopDatabase(File(root, "shop.db"))
        val activation = mockk<ActivationRepository> {
            every { observeMerchantCode() } returns MutableStateFlow("CODE-A")
            coEvery { getMerchantCode() } returns "CODE-A"
        }
        val repository = CustomerRepositoryImpl(
            database.customerDao(), database.transactionDao(), sync, activation, scope,
            RemoteWriteJournal(createDesktopDataStore(File(root, "journal.preferences_pb"), scope)),
        )
        repository.getAllCustomers().first { list -> list.any { it.id == 1L } } // the listener is connected
        Emulator.rtdbRelay.cut()

        val id = repository.insertCustomer(Customer(name = "offline", phone = ""))
        delay(2_000)
        assertEquals(SyncStatus.PENDING.name, database.customerDao().getCustomerById(id)!!.syncStatus)

        Emulator.rtdbRelay.restore()
        eventually { "offline" in Emulator.rtdb("merchants/CODE-A/customers/$id") }
        repository.getAllCustomers().first { list -> list.any { it.id == id && it.syncStatus == SyncStatus.SYNCED } }
        scope.cancel()
        database.close()
    }
}
