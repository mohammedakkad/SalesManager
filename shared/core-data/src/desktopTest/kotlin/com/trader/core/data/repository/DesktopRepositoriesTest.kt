package com.trader.core.data.repository

import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.DESKTOP_DB_FILE
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.ProductEntity
import com.trader.core.data.local.entity.ProductUnitEntity
import com.trader.core.domain.model.StockLevel
import com.trader.core.domain.repository.LowStockAlertSettings
import com.trader.core.domain.repository.MerchantContext
import com.trader.core.domain.repository.StockRepository
import java.io.File
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** The shared repositories against a real desktop database. */
class DesktopRepositoriesTest {
    private val root = kotlin.io.path.createTempDirectory("desktop-repos").toFile()
    private val db = openDesktopDatabase(File(root, DESKTOP_DB_FILE))
    private var activeMerchant = "A"
    private val merchant = object : MerchantContext {
        override suspend fun currentCode() = activeMerchant
        override fun observeCode() = kotlinx.coroutines.flow.flowOf(activeMerchant)
    }
    // Starting, cancelling and rejecting a session never touch stock; any call would fail the test.
    private val unusedStock = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(StockRepository::class.java)) { _, method, _ ->
        error("unexpected stock call: ${method.name}")
    } as StockRepository
    private val inventory = InventoryRepositoryImpl(db.inventoryDao(), db.productDao(), unusedStock, merchant, db)

    @AfterTest fun cleanUp() { db.close(); root.deleteRecursively() }

    private suspend fun seedProduct(quantity: Double) {
        db.productDao().insertProduct(ProductEntity("p", null, "منتج", "", null, "A", 1, 1, "SYNCED"))
        db.productDao().insertUnits(listOf(ProductUnitEntity(id = "u", productId = "p", unitType = "PIECE", unitLabel = "حبة",
            price = 10.0, costPrice = 6.0, quantityInStock = quantity, itemsPerCarton = null, lowStockThreshold = 2.0,
            isDefault = true, createdAt = 1, updatedAt = 1, syncStatus = "SYNCED")))
    }

    @Test fun inventorySessionsBelongToTheActiveMerchantOnly() = runBlocking {
        seedProduct(quantity = 5.0)
        assertFailsWith<IllegalArgumentException> { inventory.startNewSession("B") }
        assertTrue(db.inventoryDao().getAllSessionsOnce().isEmpty())

        val session = inventory.startNewSession("A")
        assertEquals(1, inventory.getSessionItems(session).first().size)

        activeMerchant = "B"
        assertFailsWith<IllegalArgumentException> { inventory.cancelSession(session) }
        assertEquals("IN_PROGRESS", db.inventoryDao().getSessionById(session)?.status)
    }

    @Test fun lowStockUnitsBecomeCandidatesOnceUntilTheCooldownPasses() = runBlocking {
        seedProduct(quantity = 1.0)
        val alerts = LowStockAlertRepositoryImpl(db, db.productDao(), db.lowStockAlertDao())
        val first = alerts.getNotificationCandidates(nowMillis = 1_000, cooldownMillis = 500)
        assertEquals(listOf(StockLevel.LOW), first.map { it.status })
        alerts.markNotified(first, notifiedAt = 1_000)
        assertTrue(alerts.getNotificationCandidates(nowMillis = 1_100, cooldownMillis = 500).isEmpty())
        assertEquals(1, alerts.getNotificationCandidates(nowMillis = 1_600, cooldownMillis = 500).size)
    }

    @Test fun reportsAndDashboardReadTheSameDatabase() = runBlocking {
        seedProduct(quantity = 5.0)
        val value = ReportsRepositoryImpl(db.invoiceItemDao(), db.productDao(), db.transactionDao()).observeInventoryValue().first()
        assertEquals(30.0, value.costValue)
        assertEquals(50.0, value.saleValue)
        assertEquals(0.0, DashboardAnalyticsRepositoryImpl(db.transactionDao(), db.invoiceItemDao()).observeTotalOutstandingDebt().first())
    }

    @Test fun lowStockSettingsDefaultAndPersist() = runBlocking {
        val job = Job()
        val settings = LowStockSettingsRepositoryImpl(createDesktopDataStore(File(root, "s.preferences_pb"), CoroutineScope(Dispatchers.IO + job)))
        assertEquals(LowStockAlertSettings(enabled = true, preferredHour = LowStockAlertSettings.MORNING_HOUR), settings.getSettings())
        settings.setEnabled(false)
        settings.setPreferredHour(20)
        assertEquals(LowStockAlertSettings(enabled = false, preferredHour = 20), settings.getSettings())
        job.cancelAndJoin()
    }
}
