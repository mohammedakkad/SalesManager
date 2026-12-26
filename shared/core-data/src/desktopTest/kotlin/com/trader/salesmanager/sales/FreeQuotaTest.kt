package com.trader.salesmanager.sales

import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.DESKTOP_DB_FILE
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.domain.free.FreeLimitReached
import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeUsage
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.Transaction
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

/** The limits of free use on the real journal of sales. */
class FreeQuotaTest {
    private val root = kotlin.io.path.createTempDirectory("free-quota").toFile()
    private val database: AppDatabase = openDesktopDatabase(File(root, DESKTOP_DB_FILE))
    private val journal = database.saleOutboxDao()

    /** Wednesday, the 16th: neither the first day of a week nor of a month. */
    private var today = calendar(2030, Calendar.JANUARY, 16)
    private val quota = FreeQuotaImpl(journal) { today.clone() as Calendar }
    private val commands = SaleCommands(database, allowNewSale = { if (FreeUse.isFree(it)) quota.requireRoom() })

    @AfterTest fun cleanUp() { database.close(); root.deleteRecursively() }

    private fun calendar(year: Int, month: Int, day: Int, hour: Int = 12) =
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Hebron"), Locale.GERMANY).apply { clear(); set(year, month, day, hour, 0) }

    private suspend fun sell(operation: String, merchant: String = FreeUse.MERCHANT): Long =
        commands.create(operation, merchant, Transaction(customerId = -1, amount = 5.0, isPaid = false, date = 1), emptyList())

    /** [count] sales as they stand in the journal after a day that has passed. */
    private suspend fun soldOn(day: Calendar, count: Int, kind: String = "CREATE", merchant: String = FreeUse.MERCHANT) = repeat(count) {
        val number = journal.latestSequence() + 1
        journal.insert(
            com.trader.core.data.local.entity.SaleOutboxEntity(
                eventId = "e$number", operationId = "o$number", merchantId = merchant, aggregateId = number, aggregateRevision = 1,
                eventType = kind, payloadVersion = 1, payload = "{}", createdAt = day.timeInMillis, updatedAt = day.timeInMillis
            )
        )
    }

    @Test fun eachPeriodCountsFromItsOwnStart() = runBlocking {
        soldOn(calendar(2029, Calendar.DECEMBER, 31), 1)            // last month
        soldOn(calendar(2030, Calendar.JANUARY, 1, hour = 0), 1)   // this month
        soldOn(calendar(2030, Calendar.JANUARY, 13, hour = 23), 1) // Sunday, last week
        soldOn(calendar(2030, Calendar.JANUARY, 14, hour = 0), 1)  // Monday, this week
        soldOn(calendar(2030, Calendar.JANUARY, 15, hour = 23), 1) // yesterday
        soldOn(calendar(2030, Calendar.JANUARY, 16, hour = 0), 1)  // today
        soldOn(today, 4, kind = "EDIT")
        soldOn(today, 4, merchant = "M1")
        assertEquals(FreeUsage(day = 1, week = 3, month = 5), quota.observe().first())
    }

    @Test fun theLastSaleOfTheDayIsWrittenAndTheNextOneChangesNothing() = runBlocking {
        soldOn(today, FreePeriod.DAY.limit)
        val before = journal.all()
        assertEquals(FreePeriod.DAY, assertFailsWith<FreeLimitReached> { sell("one too many") }.period)
        assertEquals(before, journal.all())
        assertEquals(emptyList(), database.transactionDao().getAllOnce())

        today = calendar(2030, Calendar.JANUARY, 17)
        assertNull(quota.observe().first().reached)
        quota.requireRoom()
    }

    @Test fun aFullWeekOrMonthWaitsLongerThanADay() = runBlocking {
        soldOn(calendar(2030, Calendar.JANUARY, 14), FreePeriod.WEEK.limit)
        assertEquals(FreePeriod.WEEK, assertFailsWith<FreeLimitReached> { quota.requireRoom() }.period)
        today = calendar(2030, Calendar.JANUARY, 21) // the next Monday
        quota.requireRoom()

        soldOn(calendar(2030, Calendar.JANUARY, 2), FreePeriod.MONTH.limit - FreePeriod.WEEK.limit)
        assertEquals(FreePeriod.MONTH, assertFailsWith<FreeLimitReached> { quota.requireRoom() }.period)
        today = calendar(2030, Calendar.FEBRUARY, 1)
        quota.requireRoom()
    }

    @Test fun whatTheServerRemembersCountsBesideTheJournal() = runBlocking {
        val earlier = mapOf("2030-01-16" to 7, "2030-01-15" to 10, "2030-01-13" to 4, "2029-12-31" to 50)
        val cleared = FreeQuotaImpl(journal, flowOf(earlier)) { today.clone() as Calendar }
        soldOn(today, 2)
        assertEquals(FreeUsage(day = 9, week = 19, month = 23), cleared.observe().first())
        soldOn(today, 1)
        assertEquals(FreePeriod.DAY, assertFailsWith<FreeLimitReached> { cleared.requireRoom() }.period)
        today = calendar(2030, Calendar.FEBRUARY, 1)
        assertEquals(FreeUsage(0, 0, 0), cleared.observe().first())
    }

    @Test fun theClockCannotBeUsedToGetMore() = runBlocking {
        soldOn(today, FreePeriod.DAY.limit)
        today = calendar(2030, Calendar.JANUARY, 10)
        assertFailsWith<FreeLimitReached> { quota.requireRoom() }
        Unit
    }

    @Test fun deletingGivesNothingBackAndARepeatedSaleCostsNothing() = runBlocking {
        today = Calendar.getInstance() // the commands write the time of the device
        val ids = (1..FreePeriod.DAY.limit).map { sell("sale $it") }
        assertEquals(ids.last(), sell("sale ${FreePeriod.DAY.limit}"), "the same command again is the same sale")
        assertEquals(FreePeriod.DAY.limit, quota.observe().first().day)

        val written = database.transactionDao().getTransactionById(ids[0])!!.toDomain()
        commands.edit("edit", FreeUse.MERCHANT, written, written.copy(amount = 7.0), null)
        commands.delete("delete", FreeUse.MERCHANT, database.transactionDao().getTransactionById(ids[0])!!.toDomain())
        assertEquals(FreePeriod.DAY.limit, quota.observe().first().day)
        assertFailsWith<FreeLimitReached> { sell("after deleting") }
        assertEquals(FreePeriod.DAY.limit - 1, database.transactionDao().getAllOnce().size)
    }

    @Test fun anAccountHasNoLimit() = runBlocking {
        today = Calendar.getInstance()
        repeat(FreePeriod.DAY.limit + 1) { sell("sale $it", merchant = "M1") }
        assertEquals(FreePeriod.DAY.limit + 1, database.transactionDao().getAllOnce().size)
    }
}
