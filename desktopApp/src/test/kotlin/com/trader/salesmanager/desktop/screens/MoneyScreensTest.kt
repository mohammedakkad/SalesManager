package com.trader.salesmanager.desktop.screens

import kotlin.test.assertTrue
import com.trader.salesmanager.ui.debts.DebtContact
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Box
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

    @Test fun theDebtsShowTheirAgeAndNarrowSortAndRemind() {
        val now = 1767225600000L
        val day = 24 * 60 * 60 * 1000L
        val people = listOf("أحمد علي" to "0599123456", "سارة محمود" to "", "خالد يوسف" to "0568000111", "ليلى حسن" to "", "عمر سعيد" to "", "منى عادل" to "", "رامي ناصر" to "")
            .mapIndexed { i, (name, phone) -> Customer(id = i + 1L, name = name, phone = phone) }
        fun debt(customer: Long, amount: Double, days: Long) =
            Transaction(id = customer * 1000 + days, customerId = customer, amount = amount, isPaid = false, date = now - days * day)
        val unpaid = listOf(debt(1, 1250.0, 3), debt(1, 300.0, 45), debt(2, 80.0, 130), debt(3, 640.5, 12), debt(4, 55.0, 1), debt(5, 410.0, 70), debt(6, 90.0, 20), debt(7, 15.0, 5))
        val customers = mockk<CustomerRepository> { every { getAllCustomers() } returns MutableStateFlow(people) }
        val sales = mockk<TransactionRepository> {
            every { getAllTransactions() } returns MutableStateFlow(unpaid + unpaid[0].copy(id = 5, amount = 999.0, isPaid = true))
            for (one in people) coEvery { getUnpaidAmountByCustomer(one.id) } returns unpaid.filter { it.customerId == one.id }.sumOf { it.amount }
        }
        var opened = 0L
        val links = mutableListOf<String>()
        var width by mutableStateOf(360.dp)
        val viewModel = DebtsViewModel(customers, sales) { now }
        val contact = DebtContact("متجر النور", { links += it }, { links += it })
        open {
            Box(Modifier.requiredSize(width, 1100.dp)) { DebtsScreen({}, { opened = it }, showNavigateUp = false, contact, viewModel) }
        }
        picture("debts-phone")
        ui.onNodeWithText("من العمليات غير المدفوعة: 8").assertExists()
        ui.onNodeWithText("أقدم دين منذ 4 أشهر على سارة محمود").performClick()
        assertEquals(2L, opened)
        fun top(name: String) = ui.onNode(hasText(name) and hasClickAction()).getBoundsInRoot().top
        assertTrue(top("أحمد علي") < top("سارة محمود"))
        ui.onNodeWithText("الأقدم").performClick()
        assertTrue(top("أحمد علي") > top("سارة محمود"))
        ui.onNodeWithText("شهر إلى 3 أشهر").performClick()
        ui.onNodeWithText("سارة محمود").assertDoesNotExist()
        ui.onNodeWithText("زبائن عليهم دين عمره شهر إلى 3 أشهر: 2").assertExists()
        picture("debts-narrowed")
        ui.onNodeWithText("عرض الكل").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("0599")
        ui.onNodeWithText("خالد يوسف").assertDoesNotExist()
        ui.onNodeWithContentDescription("تذكير أحمد علي").performClick()
        ui.onNodeWithText("تذكير واتساب 970").performClick()
        assertEquals("https://wa.me/970599123456", links.single().substringBefore('?'))
        assertEquals(
            "مرحبًا أحمد علي، نذكّرك بأن المبلغ المتبقي عليك هو 1,550.00 ₪. شكرًا لك.\nمتجر النور",
            java.net.URLDecoder.decode(links.single().substringAfter("text="), "UTF-8")
        )
        ui.runOnIdle { width = 960.dp }
        ui.waitForIdle()
        picture("debts-wide")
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
