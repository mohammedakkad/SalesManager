package com.trader.core.data.background

import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.CustomerEntity
import com.trader.core.data.local.entity.TransactionEntity
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

class DesktopDebtReminderJobTest {
    private val hour = 3_600_000L
    private val root = createTempDirectory("desktop-debt").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val database = openDesktopDatabase(File(root, "shop.db"))
    private val store = createDesktopDataStore(File(root, "settings.preferences_pb"), scope)
    private val notices = mutableListOf<Pair<String, String>>()
    private var time = 1_000 * hour
    private val job = DesktopDebtReminderJob(database, store, { title, body -> notices += title to body }) { time }

    @AfterTest fun cleanUp() { scope.cancel(); database.close(); root.deleteRecursively() }

    @Test fun remindsOfOldUnpaidDebtsEveryEightHoursAcrossRestarts(): Unit = runBlocking {
        database.customerDao().upsertCustomer(CustomerEntity(id = 2, name = "FIRST", createdAt = 0))
        listOf(1L to 12.0, 2L to 18.0).forEach { (id, amount) ->
            database.transactionDao().insertTransaction(TransactionEntity(id = id, customerId = 2, amount = amount, isPaid = false, date = 0))
        }
        database.transactionDao().insertTransaction(TransactionEntity(id = 3, customerId = 2, amount = 99.0, isPaid = true, date = 0))

        assertEquals(8 * hour, job.runIfDue()) // first ever start: the period begins
        time += 3 * hour
        assertEquals(5 * hour, job.runIfDue())
        assertTrue(notices.isEmpty())

        time += 6 * hour // the application was closed past the due time
        job.runIfDue()
        assertEquals("💰 تذكير: FIRST", notices.single().first)
        assertTrue("2 فواتير" in notices.single().second || "٢ فواتير" in notices.single().second, notices.single().second)
        job.runIfDue()
        assertEquals(1, notices.size)
    }
}
