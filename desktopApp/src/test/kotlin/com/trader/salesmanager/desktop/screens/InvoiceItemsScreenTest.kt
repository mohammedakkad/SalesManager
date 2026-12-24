package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.domain.repository.ProductRepository
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsContent
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsViewModel
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class InvoiceItemsScreenTest : ScreenTest() {
    @Test fun aSearchedProductIsAddedAndConfirmedWithItsTotal() {
        val unit = ProductUnit("u", "water", unitLabel = "حبة", price = 4.5, quantityInStock = 40.0, isDefault = true)
        val water = ProductWithUnits(Product(id = "water", name = "ماء معدني", barcode = "6223001234567"), listOf(unit))
        val products = mockk<ProductRepository>(relaxed = true) {
            every { getAllProducts() } returns MutableStateFlow(listOf(water))
        }
        val viewModel = InvoiceItemsViewModel(products)
        val confirmed = mutableListOf<Pair<Int, Double>>()
        open {
            InvoiceItemsContent("أحمد علي", {}, null, { lines, total -> confirmed += lines.size to total }, viewModel,
                barcodeScanner = null)
        }
        ui.onAllNodesWithContentDescription("مسح الباركود").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        ui.onNodeWithContentDescription("البحث عن صنف").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("6223001234567")
        ui.onNodeWithText("ماء معدني").performClick()
        ui.onNodeWithContentDescription("زيادة كمية ماء معدني (حبة)").performClick()
        ui.waitForIdle()
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithContentDescription("البحث عن صنف"))
        picture("invoice-items")
        ui.onNode(hasText("تأكيد", substring = true)).performClick()
        assertEquals(listOf(1 to 9.0), confirmed)
    }
}
