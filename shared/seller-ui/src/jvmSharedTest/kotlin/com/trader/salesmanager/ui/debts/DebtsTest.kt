package com.trader.salesmanager.ui.debts

import androidx.lifecycle.ViewModelStore
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.TransactionRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DebtsTest {
    private val store = ViewModelStore()
    private val now = 1767225600000L
    private val day = 24 * 60 * 60 * 1000L

    @Before fun start() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun stop() { store.clear(); Dispatchers.resetMain() }

    private fun sale(id: Long, customer: Long, amount: Double, date: Long, paid: Boolean = false) =
        Transaction(id = id, customerId = customer, amount = amount, isPaid = paid, date = date)

    private fun state(customers: List<Customer>, sales: List<Transaction>): DebtsUiState {
        val people = mockk<CustomerRepository> { every { getAllCustomers() } returns MutableStateFlow(customers) }
        val ledger = mockk<TransactionRepository> {
            every { getAllTransactions() } returns MutableStateFlow(sales)
            coEvery { getUnpaidAmountByCustomer(any()) } coAnswers { sales.filter { it.customerId == firstArg<Long>() && !it.isPaid }.sumOf { it.amount } }
        }
        return DebtsViewModel(people, ledger) { now }.also { store.put("debts", it) }.uiState.value
    }

    @Test fun theAgesAddUpToTheTotalAndHaveTheLimitsOfTheReports() {
        val month = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.MONTH, -1) }.timeInMillis
        val quarter = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.MONTH, -3) }.timeInMillis
        val week = now - 7 * day
        val state = state(
            listOf(Customer(1, "أ"), Customer(2, "ب"), Customer(3, "ج")),
            listOf(
                sale(1, 1, 1.0, week + 1), sale(2, 1, 2.0, week), sale(3, 1, 4.0, month + 1), sale(4, 2, 8.0, month),
                sale(5, 2, 16.0, quarter + 1), sale(6, 2, 32.0, quarter), sale(7, 3, 64.0, week, paid = true), sale(8, 9, 128.0, week)
            )
        )
        assertEquals(mapOf(DebtAge.WEEK to 1.0, DebtAge.MONTH to 6.0, DebtAge.QUARTER to 24.0, DebtAge.OLDER to 32.0), state.byAge)
        assertEquals(63.0, state.total, 0.0) // neither what was paid nor the sales of a customer who was deleted
        assertEquals(state.total, state.byAge.values.sum(), 0.0)
        assertEquals(6, state.sales)
        assertEquals(listOf(2L, 1L), state.debts.map { it.customer.id })
        assertEquals(2L, state.oldest?.customer?.id)
    }

    @Test fun theOldestSaleIsCountedInWholeDaysAndNeverInTheFuture() {
        val state = state(listOf(Customer(1, "أ"), Customer(2, "ب")), listOf(sale(1, 1, 5.0, now - 3 * day - 1), sale(2, 1, 5.0, now), sale(3, 2, 1.0, now + day)))
        assertEquals(listOf(3, 0), state.debts.map { it.oldestDays })
        assertEquals(listOf(2, 1), state.debts.map { it.sales })
        assertNull(DebtsUiState().oldest)
    }

    @Test fun theRowsAreSortedNarrowedAndSearched() {
        val rows = listOf(
            CustomerDebt(Customer(1, "سامر", "0599"), 10.0, 1, 40, mapOf(DebtAge.QUARTER to 10.0)),
            CustomerDebt(Customer(2, "أحمد", "0568"), 30.0, 1, 2, mapOf(DebtAge.WEEK to 30.0)),
            CustomerDebt(Customer(3, "ليلى"), 20.0, 2, 100, mapOf(DebtAge.WEEK to 5.0, DebtAge.OLDER to 15.0))
        )
        fun ids(order: DebtOrder, age: DebtAge? = null, query: String = "") = rows.arranged(order, age, query).map { it.customer.id }
        assertEquals(listOf(2L, 3L, 1L), ids(DebtOrder.LARGEST))
        assertEquals(listOf(3L, 1L, 2L), ids(DebtOrder.OLDEST))
        assertEquals(listOf(2L, 1L, 3L), ids(DebtOrder.NAME))
        assertEquals(listOf(2L, 3L), ids(DebtOrder.LARGEST, DebtAge.WEEK))
        assertEquals(listOf(1L), ids(DebtOrder.LARGEST, query = " 0599 "))
        assertEquals(emptyList<Long>(), ids(DebtOrder.LARGEST, DebtAge.OLDER, "سامر"))
    }

    @Test fun ageAndCountAreWrittenAsTheyAreSaid() {
        assertEquals(
            listOf("اليوم", "منذ يوم", "منذ يومين", "منذ 10 أيام", "منذ 11 يومًا", "منذ 59 يومًا", "منذ شهرين", "منذ 11 شهرًا", "منذ 12 شهرًا", "منذ أكثر من سنة", "منذ أكثر من سنتين"),
            listOf(0, 1, 2, 10, 11, 59, 60, 330, 364, 365, 800).map(::agoText)
        )
        assertEquals(listOf("عملية واحدة", "عمليتان", "3 عمليات", "11 عملية"), listOf(1, 2, 3, 11).map(::salesText))
    }

    @Test fun theReminderNamesNoStoreThatHasNoName() {
        val link = reminderLink("972", Customer(1, "سامر & شركاه", "059-912 3456"), 1250.0, " ")
        assertEquals("https://wa.me/972599123456", link.substringBefore('?'))
        assertEquals(1, link.count { it == '&' || it == '?' }) // the name cannot add a parameter
        assertEquals("شكرًا لك.", java.net.URLDecoder.decode(link.substringAfter("text="), "UTF-8").takeLast(9))
    }
}
