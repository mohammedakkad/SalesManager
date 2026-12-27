package com.trader.core.data.remote.contract

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.remote.FreeUserService
import com.trader.core.data.repository.FreeRegistrationImpl
import com.trader.core.data.repository.STORE_NAME_PREFERENCE
import com.trader.core.domain.free.DeviceIdentity
import com.trader.core.domain.free.FreeLimitReached
import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.sales.EarlierFreeUse
import com.trader.salesmanager.sales.FreeQuotaImpl
import com.trader.salesmanager.sales.SaleCommands
import com.trader.salesmanager.sales.dayKey
import java.io.File
import java.util.Calendar
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** The register of free use against the emulator, with the real journal of sales. */
class FreeUserContractTest {
    private val root = createTempDirectory("firebase-free-user").toFile()
    /** Another device in every test: without a connection the SDK would answer from what an earlier test read. */
    private val device = DeviceIdentity((UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""), "Android 14", "Pixel 8", "1.3.3")
    private val today get() = Calendar.getInstance().dayKey()

    /** The application's data on one device, until it is cleared. */
    private inner class Installation(name: String) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store: DataStore<Preferences> = createDesktopDataStore(File(root, "$name.preferences_pb"), scope)
        val database: AppDatabase = openDesktopDatabase(File(root, "$name.db"))
        val earlier = EarlierFreeUse(store)
        val quota = FreeQuotaImpl(database.saleOutboxDao(), earlier.days)
        val registration = FreeRegistrationImpl(store, database.saleOutboxDao(), FreeUserService(), { device })
        private val sales = SaleCommands(database, allowNewSale = { quota.requireRoom() })

        suspend fun sell(count: Int) = repeat(count) {
            sales.create("sale $it", FreeUse.MERCHANT, Transaction(customerId = -1, amount = 5.0, isPaid = false, date = 1), emptyList())
        }

        suspend fun signIn(code: String) { store.edit { it[stringPreferencesKey(MERCHANT_CODE_PREFERENCE)] = code } }

        suspend fun close() { scope.coroutineContext.job.cancelAndJoin(); database.close() }
    }

    @BeforeTest fun setUp() {
        Emulator.startSdk(File(root, "sdk"))
        Emulator.rtdbRelay.restore()
        Emulator.reset()
        Emulator.rtdbPut("free_users", "null")
    }

    private fun contract(block: suspend () -> Unit) = runBlocking { withTimeout(120_000) { block() } }

    @Test fun clearingTheDataDoesNotGiveNewSales() = contract {
        val first = Installation("first")
        assertTrue(first.registration.register())
        first.signIn(FreeUse.MERCHANT)
        first.store.edit { it[STORE_NAME_PREFERENCE] = "محل النور" }
        val reporting = first.scope.launch { first.registration.run() }
        first.sell(7)
        eventually { "\"$today\":7" in Emulator.rtdb("free_users/${device.key}/days") }
        reporting.cancelAndJoin()
        first.close()

        val cleared = Installation("cleared")
        assertEquals(0, cleared.quota.observe().first().day)
        assertTrue(cleared.registration.register())
        assertEquals(listOf(7, 7, 7), cleared.quota.observe().first().let { listOf(it.day, it.week, it.month) })
        cleared.signIn(FreeUse.MERCHANT)
        cleared.scope.launch { cleared.registration.run() }
        cleared.sell(3)
        assertEquals(FreePeriod.DAY, assertFailsWith<FreeLimitReached> { cleared.quota.requireRoom() }.period)
        eventually { "\"$today\":10" in Emulator.rtdb("free_users/${device.key}/days") }

        val user = assertNotNull(FreeUserService().find(device.key))
        assertEquals(listOf(device.key, "Android 14", "Pixel 8", "1.3.3"), listOf(user.device, user.platform, user.model, user.appVersion))
        assertEquals(mapOf(today to 10), user.days)
        assertTrue(assertNotNull(user.startedAt) <= assertNotNull(user.lastSeenAt))
        assertNull(user.activatedAt)

        // A code ends free use; the register learns that it did, not which code it was.
        cleared.signIn("CODE-C")
        eventually { "activatedAt" in Emulator.rtdb("free_users/${device.key}") }
        assertFalse("CODE-C" in Emulator.rtdb("free_users"))
        cleared.close()
    }

    @Test fun salesThatAreStillInTheJournalAreNotCountedTwice() = contract {
        // As after an update: free use was in use before there was a register.
        val phone = Installation("updated")
        phone.sell(4)
        phone.signIn(FreeUse.MERCHANT)
        phone.scope.launch { phone.registration.run() }
        eventually { "\"$today\":4" in Emulator.rtdb("free_users/${device.key}/days") }
        phone.store.edit { it.remove(stringPreferencesKey("free_use_earlier")) }
        assertTrue(phone.registration.register())
        assertEquals(4, phone.quota.observe().first().day)
        phone.close()
    }

    @Test fun theFirstStartWaitsForTheServerAndLaterOnesDoNot() = contract {
        val phone = Installation("offline")
        Emulator.rtdbRelay.cut()
        assertFalse(phone.registration.register())
        assertFalse(phone.earlier.isKnown())
        Emulator.rtdbRelay.restore()
        assertTrue(phone.registration.register())
        Emulator.rtdbRelay.cut()
        assertTrue(phone.registration.register())
        Emulator.rtdbRelay.restore()
        phone.close()
    }

    @Test fun aClosedRegisterStopsNobody() = contract {
        // Until its rules are published the server refuses the path. This key is refused by the rules of the test.
        val phone = Installation("refused")
        val registration = FreeRegistrationImpl(phone.store, phone.database.saleOutboxDao(), FreeUserService(), { device.copy(key = "not-a-digest") })
        assertTrue(registration.register())
        assertFalse(phone.earlier.isKnown())
        phone.sell(1)
        assertEquals(1, phone.quota.observe().first().day)
        phone.close()
    }
}
