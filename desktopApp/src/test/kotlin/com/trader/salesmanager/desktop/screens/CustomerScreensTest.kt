package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.TransactionRepository
import com.trader.salesmanager.ui.customers.addedit.AddEditCustomerScreen
import com.trader.salesmanager.ui.customers.addedit.AddEditCustomerViewModel
import com.trader.salesmanager.ui.customers.details.CustomerDetailsContent
import com.trader.salesmanager.ui.customers.details.CustomerDetailsViewModel
import com.trader.salesmanager.ui.customers.list.CustomersScreen
import com.trader.salesmanager.ui.customers.list.CustomersViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class CustomerScreensTest : ScreenTest() {
    private val customer = Customer(id = 7, name = "أحمد علي", phone = "0599123456")
    private val customers = mockk<CustomerRepository>(relaxed = true) {
        every { getAllCustomers() } returns MutableStateFlow(listOf(customer))
        coEvery { getCustomerById(7) } returns customer
        coEvery { getPhoneConflict(any(), any()) } returns null
    }

    @Test fun theListOpensACustomerAndAsksBeforeDeleting() {
        coEvery { customers.getTransactionCount(7) } returns 3
        val viewModel = CustomersViewModel(customers)
        var opened = 0L
        open { CustomersScreen({}, { opened = it }, {}, viewModel = viewModel) }
        passTime(1_000)
        assertRightOf(ui.onNodeWithText("أ", useUnmergedTree = true), ui.onNodeWithText("أحمد علي", useUnmergedTree = true))
        picture("customers")
        ui.onNodeWithText("أحمد علي").performClick()
        assertEquals(7L, opened)
        ui.onNodeWithContentDescription("حذف الزبون").performClick()
        ui.onNodeWithText("يملك 3 عملية مرتبطة").assertExists()
        coVerify(exactly = 0) { customers.deleteCustomer(any()) }
        ui.onNodeWithText("حذف رغم ذلك").performClick()
        coVerify(timeout = 5_000) { customers.deleteCustomer(customer) }
    }

    @Test fun aNewCustomerIsSavedOnceTheNameIsValid() {
        val viewModel = AddEditCustomerViewModel(customers)
        var left = 0
        open { AddEditCustomerScreen(null, { left++ }, viewModel) }
        ui.onNode(hasSetTextAction() and hasText("اسم الزبون *")).performTextInput("سامر")
        ui.onNode(hasSetTextAction() and hasText("رقم الهاتف")).performTextInput("0599000111")
        passTime(1_000)
        assertEquals(true, viewModel.uiState.value.canSave)
        picture("customer-add")
        ui.runOnIdle { viewModel.save() }
        ui.waitUntil(5_000) { left == 1 }
        coVerify(exactly = 1) { customers.insertCustomer(match { it.name == "سامر" && it.phone == "0599000111" }) }
    }

    @Test fun thePageShowsTheDebtAndHandsContactAndStatementToThePlatform() {
        val sale = Transaction(id = 21, customerId = 7, amount = 33.75, isPaid = false, date = 1767225600000L)
        val transactions = mockk<TransactionRepository>(relaxed = true) {
            every { getTransactionsByCustomer(7) } returns MutableStateFlow(listOf(sale))
            coEvery { getUnpaidAmountByCustomer(7) } returns 33.75
        }
        val viewModel = CustomerDetailsViewModel(customers, transactions, 7)
        val done = mutableListOf<Any>()
        open {
            CustomerDetailsContent(7, {}, {}, {}, { done += it }, viewModel, isExporting = false,
                onExportStatement = { who, rows -> done += who.name to rows.map { it.id } },
                onCall = { done += it }, onOpenWhatsApp = { done += it })
        }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithContentDescription("تعديل الزبون"))
        ui.onNodeWithText("إجمالي الديون").assertExists()
        ui.mainClock.advanceTimeBy(5_000)
        ui.onAllNodes(hasText("33.75")).fetchSemanticsNodes().let { assertEquals(2, it.size) }
        picture("customer-details")
        ui.onNodeWithText("اتصال مباشر").performClick()
        ui.onNodeWithText("واتساب 970").performClick()
        ui.onNodeWithText("كشف حساب PDF").performClick()
        ui.onNodeWithText("غير مدفوع").performScrollTo().performClick()
        assertEquals(listOf<Any>("0599123456", "https://wa.me/970599123456", "أحمد علي" to listOf(21L), 21L), done)
    }
}
