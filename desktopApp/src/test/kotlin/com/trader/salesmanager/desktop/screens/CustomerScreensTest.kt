package com.trader.salesmanager.desktop.screens

import kotlin.test.assertTrue
import com.trader.salesmanager.ui.components.LocalWideLayout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.assertIsEnabled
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
import com.trader.salesmanager.ui.customers.addedit.CustomerFormSheet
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
        assertRightOf(ui.onNodeWithText("أحمد علي", useUnmergedTree = true), ui.onNodeWithContentDescription("حذف الزبون"))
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
        open { CustomerFormSheet(null, { left++ }, viewModel) }
        ui.onNode(hasSetTextAction() and hasText("اسم الزبون *")).performTextInput("سامر")
        ui.onNode(hasSetTextAction() and hasText("رقم الهاتف")).performTextInput("0599000111")
        passTime(1_000)
        assertEquals(true, viewModel.uiState.value.canSave)
        picture("customer-add")
        ui.runOnIdle { viewModel.save() }
        ui.waitUntil(5_000) { left == 1 }
        coVerify(exactly = 1) { customers.insertCustomer(match { it.name == "سامر" && it.phone == "0599000111" }) }
    }

    @Test fun theFormIsADialogInAWideWindowAndClosesByItsButton() {
        val viewModel = AddEditCustomerViewModel(customers)
        var closed = 0
        open { CompositionLocalProvider(LocalWideLayout provides true) { CustomerFormSheet(7, { closed++ }, viewModel) } }
        ui.waitUntil(5_000) { viewModel.uiState.value.name == "أحمد علي" }
        ui.onNodeWithText("حفظ التعديلات").assertIsEnabled()
        picture("customer-edit-dialog")
        ui.onNodeWithContentDescription("إغلاق").performClick()
        assertEquals(1, closed)
        coVerify(exactly = 0) { customers.updateCustomer(any()) }
    }

    @Test fun aFormThatIsShownAgainKeepsWhatWasTyped() {
        val viewModel = AddEditCustomerViewModel(customers)
        var shown by mutableStateOf(true)
        open { if (shown) CustomerFormSheet(7, {}, viewModel) }
        ui.waitUntil(5_000) { viewModel.uiState.value.name == "أحمد علي" }
        ui.runOnIdle { viewModel.updateName("أحمد سالم"); shown = false }
        ui.waitForIdle()
        ui.runOnIdle { shown = true }
        ui.waitForIdle()
        assertEquals("أحمد سالم", viewModel.uiState.value.name)
    }

    @Test fun theAddButtonShrinksOnTheWayDownAndNeverCoversTheLastRow() {
        val many = (1L..40L).map { Customer(id = it, name = "زبون رقم $it") }
        val all = mockk<CustomerRepository>(relaxed = true) { every { getAllCustomers() } returns MutableStateFlow(many) }
        open { Box(Modifier.requiredSize(360.dp, 640.dp)) { CustomersScreen({}, {}, {}, viewModel = remember { CustomersViewModel(all) }) } }
        passTime(1_000)
        val button = ui.onNode(hasClickAction() and hasAnyDescendant(hasContentDescription("إضافة زبون")), useUnmergedTree = true)
        fun width() = button.getBoundsInRoot().let { it.right - it.left }
        val whole = width()
        picture("customers-fab")
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(39)
        ui.waitForIdle()
        picture("customers-fab-end")
        assertTrue(width() < whole / 1.5f, "still ${width()} of $whole")
        assertTrue(ui.onNodeWithText("زبون رقم 40", useUnmergedTree = true).getBoundsInRoot().bottom <= button.getBoundsInRoot().top)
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
