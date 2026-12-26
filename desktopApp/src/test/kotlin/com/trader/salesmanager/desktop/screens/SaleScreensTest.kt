package com.trader.salesmanager.desktop.screens

import com.trader.core.domain.model.Customer
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.ReturnSummary
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.CashBoxMissing
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.InvoiceItemRepository
import com.trader.core.domain.repository.MerchantContext
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.SaleActions
import com.trader.core.domain.repository.TransactionRepository
import com.trader.salesmanager.ui.returns.ReturnProcessScreen
import com.trader.salesmanager.ui.returns.ReturnViewModel
import com.trader.salesmanager.ui.transactions.addedit.AddEditTransactionContent
import com.trader.salesmanager.ui.transactions.addedit.AddEditTransactionViewModel
import com.trader.salesmanager.ui.transactions.details.InvoiceExportAction
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsContent
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsViewModel
import com.trader.salesmanager.ui.transactions.list.TransactionsScreen
import com.trader.salesmanager.ui.transactions.list.TransactionsViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class SaleScreensTest : ScreenTest() {
    private val sale = Transaction(id = 41, customerId = 7, customerName = "أحمد علي", amount = 9.0, isPaid = false,
        date = 1767225600000L, hasItems = true)
    private val item = InvoiceItem(id = "i", transactionId = 41, productId = "water", productName = "ماء معدني",
        unitId = "u", unitLabel = "حبة", quantity = 2.0, pricePerUnit = 4.5, totalPrice = 9.0)
    private val sales = mockk<TransactionRepository>(relaxed = true) {
        every { getAllTransactions() } returns MutableStateFlow(listOf(sale))
        every { observeTransactionById(41) } returns MutableStateFlow(sale)
    }
    private val items = mockk<InvoiceItemRepository>(relaxed = true) {
        every { getItemsForTransaction(41) } returns MutableStateFlow(listOf(item))
        coEvery { getItemsForTransactionOnce(41) } returns listOf(item)
    }
    private val returns = mockk<ReturnRepository>(relaxed = true) {
        every { getReturnsByTransaction(41) } returns MutableStateFlow(emptyList())
        coEvery { getReturnSummary(any(), any()) } returns ReturnSummary.NONE
        coEvery { getAlreadyReturnedQty(any(), any()) } returns 0.0
    }
    private val customers = mockk<CustomerRepository>(relaxed = true) {
        every { getAllCustomers() } returns MutableStateFlow(emptyList())
    }
    private val account = mockk<ActivationRepository>(relaxed = true) { coEvery { getMerchantCode() } returns "M-1" }
    private val actions = mockk<SaleActions>(relaxed = true)

    @Test fun theListOpensASale() {
        val viewModel = TransactionsViewModel(sales, actions, account)
        var opened = 0L
        open { TransactionsScreen({}, { opened = it }, {}, viewModel) }
        picture("sales")
        ui.onNodeWithText("أحمد علي").performClick()
        assertEquals(41L, opened)
    }

    @Test fun aSaleIsSavedOnceWithItsAmount() {
        val payments = mockk<PaymentMethodRepository> { every { getAllPaymentMethods() } returns MutableStateFlow(emptyList()) }
        coEvery { actions.create(any(), any(), any(), any()) } returns 50
        val viewModel = AddEditTransactionViewModel(sales, customers, mockk(relaxed = true), mockk(relaxed = true), items,
            account, actions, SavedStateHandle())
        var left = 0
        open { AddEditTransactionContent(null, null, { left++ }, { _, _ -> }, viewModel, payments) }
        ui.onNode(hasSetTextAction() and hasText("المبلغ الإجمالي ₪ *")).assertIsDisplayed().performTextInput("25.5")
        picture("sale-add")
        ui.onNodeWithText("حفظ العملية").assertIsDisplayed().performClick()
        ui.waitUntil(5_000) { left == 1 }
        coVerify(exactly = 1) { actions.create(any(), "M-1", match { it.amount == 25.5 }, emptyList()) }
    }

    /** The page is built again when a phone is turned, and then asks for the sale once more. */
    @Test fun turningThePhoneKeepsWhatWasChangedInASale() {
        val payments = mockk<PaymentMethodRepository> { every { getAllPaymentMethods() } returns MutableStateFlow(emptyList()) }
        coEvery { sales.getTransactionById(41) } returns sale.copy(hasItems = false)
        coEvery { items.getItemsForTransactionOnce(41) } returns emptyList()
        coEvery { customers.getCustomerById(any()) } answers { Customer(id = firstArg(), name = "أحمد علي") }
        val viewModel = AddEditTransactionViewModel(sales, customers, mockk(relaxed = true), mockk(relaxed = true), items,
            account, actions, SavedStateHandle())
        var shown by mutableStateOf(true)
        open { if (shown) AddEditTransactionContent(41, 7, {}, { _, _ -> }, viewModel, payments) }
        ui.onNode(hasSetTextAction() and hasText("المبلغ الإجمالي ₪ *")).performTextReplacement("30")
        ui.runOnIdle { viewModel.updateNote("بعد الخصم"); viewModel.selectCustomer(Customer(id = 8, name = "سارة")) }
        shown = false
        ui.waitForIdle()
        shown = true
        ui.waitForIdle()
        val state = viewModel.uiState.value
        assertEquals(Triple("30", "بعد الخصم", 8L), Triple(state.amount, state.note, state.selectedCustomer?.id))
    }

    @Test fun thePageHandsThePdfAndTheTextToThePlatform() {
        val viewModel = TransactionDetailsViewModel(41, sales, items, mockk(relaxed = true), returns, customers, actions, account)
        val done = mutableListOf<Any>()
        open {
            TransactionDetailsContent(41, {}, {}, {}, viewModel, isExporting = false, exportAction = null,
                onExportPdf = { action, state -> done += action; done += state.invoiceItems.size },
                onShareText = { done += it.transaction!!.id })
        }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithContentDescription("تعديل العملية"))
        picture("sale-details")
        ui.onNodeWithText("طباعة").assertIsDisplayed()
        ui.onNodeWithText("مشاركة PDF").performClick()
        ui.onNodeWithText("طباعة").performClick()
        ui.onNodeWithText("مشاركة نصية سريعة").performClick()
        assertEquals(listOf<Any>(InvoiceExportAction.SHARE, 1, InvoiceExportAction.PRINT, 1, 41L), done)
    }

    @Test fun aSaleThatCannotBeDeletedSaysWhyAndStays() {
        coEvery { actions.delete(any(), any(), any()) } throws CashBoxMissing()
        val viewModel = TransactionDetailsViewModel(41, sales, items, mockk(relaxed = true), returns, customers, actions, account)
        var left = 0
        open {
            TransactionDetailsContent(41, { left++ }, {}, {}, viewModel, isExporting = false, exportAction = null,
                onExportPdf = { _, _ -> }, onShareText = {})
        }
        ui.onNodeWithContentDescription("حذف العملية").performClick()
        ui.onNode(hasText("حذف") and hasClickAction()).performClick()
        ui.onNodeWithText("لم تُحذف العملية").assertIsDisplayed()
        picture("sale-not-deleted")
        ui.onNodeWithText("حسنًا").performClick()
        ui.onNodeWithText("لم تُحذف العملية").assertDoesNotExist()
        assertEquals(0, left)
    }

    @Test fun aRunningExportBlocksTheButtons() {
        val viewModel = TransactionDetailsViewModel(41, sales, items, mockk(relaxed = true), returns, customers, actions, account)
        open {
            TransactionDetailsContent(41, {}, {}, {}, viewModel, isExporting = true, exportAction = null,
                onExportPdf = { _, _ -> }, onShareText = {})
        }
        ui.onNodeWithText("طباعة").assertIsDisplayed()
        ui.onNode(hasText("طباعة")).assertIsNotEnabled()
        ui.onNode(hasText("مشاركة PDF")).assertIsNotEnabled()
    }

    @Test fun aReturnIsConfirmedBeforeItIsRecorded() {
        val merchant = mockk<MerchantContext> { coEvery { currentCode() } returns "M-1" }
        coEvery { returns.processReturn(any(), any()) } answers { firstArg() }
        val viewModel = ReturnViewModel(returns, items, mockk<ProductRepository>(relaxed = true), merchant, 41)
        var done = 0
        open { ReturnProcessScreen(41, {}, { done++ }, viewModel) }
        picture("return")
        ui.onNode(hasText("تأكيد الإرجاع ·", substring = true)).performClick()
        ui.waitForIdle()
        coVerify(exactly = 0) { returns.processReturn(any(), any()) }
        ui.onNode(hasText("تأكيد الإرجاع") and hasClickAction() and !hasText("·", substring = true)).performClick()
        ui.waitUntil(5_000) { done == 1 }
        coVerify(exactly = 1) { returns.processReturn(match { it.originalTransactionId == 41L }, match { it.single().returnedQuantity == 2.0 }) }
    }
}
