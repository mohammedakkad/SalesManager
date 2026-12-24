package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.repository.InventoryRepository
import com.trader.core.domain.repository.MerchantContext
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.TransactionRepository
import com.trader.salesmanager.ui.inventory.reports.StockReportsScreen
import com.trader.salesmanager.ui.inventory.reports.StockReportsViewModel
import com.trader.salesmanager.ui.inventory.session.InventorySessionScreen
import com.trader.salesmanager.ui.inventory.session.InventorySessionViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class StockScreensTest : ScreenTest() {
    private val juice = ProductWithUnits(Product(id = "juice", name = "عصير برتقال"),
        listOf(ProductUnit("u", "juice", unitLabel = "حبة", price = 4.0, quantityInStock = 2.0, lowStockThreshold = 5.0, isDefault = true)))
    private val products = mockk<ProductRepository>(relaxed = true) { every { getAllProducts() } returns MutableStateFlow(listOf(juice)) }

    @Test fun theReportListsWhatIsRunningOut() {
        val sales = mockk<TransactionRepository>(relaxed = true) { every { getAllTransactions() } returns MutableStateFlow(emptyList()) }
        val viewModel = StockReportsViewModel(products, sales)
        open { StockReportsScreen({}, viewModel) }
        assertRightOf(ui.onNodeWithText("المخزن"), ui.onNodeWithText("الكاش"))
        picture("stock-reports")
        ui.onNodeWithText("تنبيهات").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("كمية منخفضة").assertExists()
        ui.onAllNodesWithText("عصير برتقال", substring = true)[0].assertExists()
    }

    @Test fun aStockCountStartsForTheOpenMerchant() {
        val counts = mockk<InventoryRepository>(relaxed = true) {
            every { getActiveSession() } returns MutableStateFlow(null)
            every { getAllSessions() } returns MutableStateFlow(emptyList())
        }
        val merchant = mockk<MerchantContext> { coEvery { currentCode() } returns "M-1" }
        val viewModel = InventorySessionViewModel(counts, products, merchant)
        open { InventorySessionScreen({}, viewModel) }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithText("جرد المخزون"))
        picture("stock-count")
        ui.onNodeWithText("بدء جرد جديد").performClick()
        coVerify(exactly = 1, timeout = 5_000) { counts.startNewSession("M-1") }
    }
}
