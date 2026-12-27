package com.trader.core.data.local

import com.trader.core.domain.free.FreeUse
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.trader.core.data.local.db.*
import com.trader.core.data.local.entity.CustomerEntity
import com.trader.core.data.local.entity.EmployeeEntity
import com.trader.core.data.local.entity.TransactionEntity
import com.trader.core.domain.model.Employee
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One database file per merchant: nothing of an earlier account is visible to the next one, and nothing is lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class MerchantDatabaseSwitchTest {
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val code = stringPreferencesKey(MERCHANT_CODE_PREFERENCE)
    private val opened = mutableListOf<AppDatabase>()

    /** A new process: same files and preferences, nothing held from before. */
    private fun restarted(): Context = object : ContextWrapper(application) {
        override fun getApplicationContext(): Context = this
    }

    @Before fun signedOut() = runBlocking {
        application.appDataStore.edit { it.remove(code) }
        Unit
    }

    @After fun close() { opened.forEach { it.close() } }

    private fun database(process: Context) = AppDatabase.build(process).also(opened::add)

    private fun sale(db: AppDatabase, customer: String) = runBlocking {
        db.customerDao().upsertCustomer(CustomerEntity(id = 1, name = customer, createdAt = 0))
        db.transactionDao().insertTransaction(TransactionEntity(id = 1, customerId = 1, amount = 10.0, isPaid = false))
    }

    private fun customers(db: AppDatabase) =
        runBlocking { db.customerDao().getCustomerById(1)?.name to db.transactionDao().getAllOnce().size }

    @Test fun anotherMerchantStartsEmptyAndTheFirstFindsTheirDataAgain() {
        var process = restarted()
        var selector = MerchantDatabaseSelector(process) {}
        val first = database(process)
        assertFalse("the first merchant of a new install keeps the open database", selector.select("A"))
        sale(first, "a-customer")

        assertTrue("another merchant needs a restart", selector.select("C"))
        assertFalse("signing in is refused until then", selector.isOpenFor("C"))

        process = restarted()
        selector = MerchantDatabaseSelector(process) {}
        val second = database(process)
        assertTrue(selector.isOpenFor("C"))
        assertEquals(null to 0, customers(second))
        sale(second, "c-customer")

        assertTrue(selector.select("A"))
        assertEquals("a-customer" to 1, customers(database(restarted())))
    }

    @Test fun anUpgradedInstallKeepsItsDataForTheSignedInMerchant() = runBlocking {
        // The database as the previous version left it: the fixed file name.
        sale(androidx.room.Room.databaseBuilder(application, AppDatabase::class.java, AppDatabase.DB_NAME)
            .allowMainThreadQueries().build().also(opened::add), "old-customer")
        application.appDataStore.edit { it[code] = "OLD" }

        val process = restarted()
        assertEquals("old-customer" to 1, customers(database(process)))
        val selector = MerchantDatabaseSelector(process) {}
        assertFalse(selector.select("OLD"))
        assertTrue(selector.select("NEW"))
    }

    @Test fun anUpgradedSignedOutInstallIsClaimedByTheMerchantItsRowsName() = runBlocking {
        val old = androidx.room.Room.databaseBuilder(application, AppDatabase::class.java, AppDatabase.DB_NAME)
            .allowMainThreadQueries().build().also(opened::add)
        sale(old, "old-customer")
        old.employeeDao().insertOrUpdate(EmployeeEntity.fromDomain(Employee(id = "e", merchantId = "OLD", name = "n", pinCode = "1")))

        val process = restarted()
        database(process)
        val selector = MerchantDatabaseSelector(process) {}
        assertTrue("a different merchant must not get the old rows", selector.select("NEW"))
        assertEquals(null to 0, customers(database(restarted())))
    }

    @Test fun theInterruptedSignInIsHandedBackOnce() {
        var restarts = 0
        val selector = MerchantDatabaseSelector(restarted()) { restarts++ }
        selector.restartToContinue("C")
        assertEquals(1, restarts)
        val next = MerchantDatabaseSelector(restarted()) {}
        assertEquals("C", next.takePendingCode())
        assertNull(next.takePendingCode())
    }

    @Test fun codesCannotLeaveTheDatabaseFolder() {
        assertEquals(AppDatabase.DB_NAME, merchantDatabaseName(null, "A"))
        assertEquals("sales_manager_AB-9.db", merchantDatabaseName("AB-9", "A"))
        assertFalse('/' in merchantDatabaseName("../x", "A"))
    }

    @Test fun freeUseTakesANewInstallAtOnceAndAnAccountNeverSeesItsRows() {
        val process = restarted()
        val selector = MerchantDatabaseSelector(process) {}
        val free = database(process)
        assertFalse(selector.select(FreeUse.MERCHANT))
        assertTrue(selector.isOpenFor(FreeUse.MERCHANT))
        sale(free, "free-customer")
        assertTrue(selector.select("A"))
        assertEquals(null to 0, customers(database(restarted())))
        assertTrue(MerchantDatabaseSelector(restarted()) {}.select(FreeUse.MERCHANT))
        assertEquals("free-customer" to 1, customers(database(restarted())))
    }

    @Test fun freeUseNeverTakesRowsThatNobodyIsKnownToOwn() = runBlocking {
        // Signed out, and the rows name no merchant.
        sale(androidx.room.Room.databaseBuilder(application, AppDatabase::class.java, AppDatabase.DB_NAME)
            .allowMainThreadQueries().build().also(opened::add), "old-customer")
        var process = restarted()
        database(process)
        assertTrue(MerchantDatabaseSelector(process) {}.select(FreeUse.MERCHANT))

        process = restarted()
        assertEquals(null to 0, customers(database(process)))
        assertTrue(MerchantDatabaseSelector(process) {}.isOpenFor(FreeUse.MERCHANT))
        application.appDataStore.edit { it[code] = FreeUse.MERCHANT }

        process = restarted() // signed in as free use, which must not read as the owner of the old rows
        assertEquals(null to 0, customers(database(process)))
        assertTrue(MerchantDatabaseSelector(process) {}.select("A"))
        assertEquals("the first account finds them as before", "old-customer" to 1, customers(database(restarted())))
    }
}
