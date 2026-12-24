package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.trader.core.domain.model.CashBox
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.core.domain.repository.TransactionRepository
import com.trader.salesmanager.ui.boxes.BoxesContent
import com.trader.salesmanager.ui.boxes.BoxesViewModel
import com.trader.salesmanager.ui.debts.DebtsScreen
import com.trader.salesmanager.ui.debts.DebtsViewModel
import com.trader.salesmanager.ui.reports.DayTransactionsScreen
import com.trader.salesmanager.ui.reports.DayTransactionsViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class MoneyScreensTest : ScreenTest() {
    private val sale = Transaction(id = 41, customerId = 7, customerName = "أحمد علي", amount = 33.75, isPaid = false, date = DAY)

    @Test fun aDebtOpensItsCustomer() {
        val customers = mockk<CustomerRepository> { every { getAllCustomers() } returns MutableStateFlow(listOf(Customer(id = 7, name = "أحمد علي"))) }
        val sales = mockk<TransactionRepository> {
            every { getAllTransactions() } returns MutableStateFlow(listOf(sale))
            coEvery { getUnpaidAmountByCustomer(7) } returns 33.75
        }
        val viewModel = DebtsViewModel(customers, sales)
        var opened = 0L
        open { DebtsScreen({}, { opened = it }, viewModel = viewModel) }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithText("الديون"))
        picture("debts")
        ui.onNodeWithText("أحمد علي").performClick()
        assertEquals(7L, opened)
    }

    @Test fun aDayShowsItsSalesAndFindsACustomer() {
        val sales = mockk<TransactionRepository> { every { getTransactionsByDate(any(), any()) } returns
            MutableStateFlow(listOf(sale, sale.copy(id = 42, customerName = "سارة محمود", isPaid = true))) }
        val viewModel = DayTransactionsViewModel(sales, DAY)
        var opened = 0L
        open { DayTransactionsScreen(DAY, {}, { opened = it }, viewModel) }
        ui.onNodeWithText("عمليات اليوم").assertExists()
        picture("day")
        ui.onNode(hasSetTextAction()).performTextInput("سارة")
        ui.waitForIdle()
        ui.onNodeWithText("أحمد علي").assertDoesNotExist()
        ui.onNodeWithText("سارة محمود").performClick()
        assertEquals(42L, opened)
    }

    @Test fun aFailedOpeningBalanceIsToldToTheUser() {
        val boxes = mockk<CashBoxRepository>(relaxed = true) {
            every { getAllBoxes() } returns MutableStateFlow(listOf(CashBox(id = "1", paymentMethodId = 1, paymentMethodName = "نقد")))
            every { getAllMovements() } returns MutableStateFlow(emptyList())
            coEvery { setInitialBalance(any(), any()) } throws IllegalStateException("القرص ممتلئ")
        }
        val payments = mockk<PaymentMethodRepository> { every { getAllPaymentMethods() } returns MutableStateFlow(emptyList()) }
        val viewModel = BoxesViewModel(boxes, payments)
        val told = mutableListOf<String>()
        open { BoxesContent({}, viewModel) { told += it } }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithText("الصناديق"))
        picture("boxes")
        ui.onAllNodesWithText("حدد الرصيد الابتدائي")[0].performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performTextInput("150")
        ui.onNode(hasText("حفظ")).performClick()
        ui.waitForIdle()
        coVerify(exactly = 1) { boxes.setInitialBalance("1", 150.0) }
        assertEquals(1, told.size)
        assertEquals(true, "القرص ممتلئ" in told.single(), told.single())
    }

    private companion object {
        const val DAY = 1767225600000L
    }
}
