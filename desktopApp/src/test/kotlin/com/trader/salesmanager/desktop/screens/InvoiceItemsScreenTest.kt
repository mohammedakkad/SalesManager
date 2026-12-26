package com.trader.salesmanager.desktop.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Box
import io.mockk.coEvery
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
    private fun product(id: String, name: String, price: Double, barcode: String? = null) = ProductWithUnits(
        Product(id = id, name = name, barcode = barcode),
        listOf(ProductUnit("$id-u", id, unitLabel = "حبة", price = price, quantityInStock = 40.0, isDefault = true))
    )
    private val water = product("water", "ماء معدني", 4.5, "6223001234567")
    private val tea = product("tea", "شاي", 7.0)
    private val products = mockk<ProductRepository>(relaxed = true) {
        every { getAllProducts() } returns MutableStateFlow(listOf(water, tea))
        coEvery { getProductById("water") } returns water
    }
    private val viewModel = InvoiceItemsViewModel(products)
    private val confirmed = mutableListOf<Pair<Int, Double>>()

    private fun openAt(width: Dp, draft: String? = null) = open {
        Box(Modifier.requiredSize(width, 700.dp)) {
            InvoiceItemsContent("أحمد علي", {}, draft, { lines, total -> confirmed += lines.size to total }, viewModel, barcodeScanner = null)
        }
    }

    @Test fun whereThereIsRoomTheProductsAreOpenBesideTheInvoice() {
        openAt(900.dp)
        ui.onNodeWithContentDescription("البحث عن صنف").assertDoesNotExist()
        ui.onNodeWithText("شاي").performClick()
        ui.waitForIdle()
        assertRightOf(ui.onNode(hasSetTextAction()), ui.onNodeWithContentDescription("زيادة كمية شاي (حبة)"))
        ui.onNode(hasSetTextAction()).performTextInput("ماء")
        ui.waitForIdle()
        ui.onNodeWithText("شاي").assertExists() // only in the invoice now
        ui.onNodeWithText("ماء معدني").performClick()
        ui.waitForIdle()
        picture("invoice-items-wide")
        ui.onNode(hasText("تأكيد", substring = true)).performClick()
        assertEquals(listOf(2 to 11.5), confirmed)
    }

    /** The page is built again when a phone is turned, and then asks for the lines of the sale once more. */
    @Test fun turningThePhoneKeepsWhatWasChanged() {
        var shown by mutableStateOf(true)
        val draft = """[{"productId":"water","unitId":"water-u","price":4.5,"displayQty":3.0,"displayWeightUnit":"KG"}]"""
        open {
            if (shown) InvoiceItemsContent("أحمد علي", {}, draft, { lines, total -> confirmed += lines.size to total }, viewModel, null)
        }
        ui.onNodeWithContentDescription("زيادة كمية ماء معدني (حبة)").performClick()
        ui.waitForIdle()
        shown = false
        ui.waitForIdle()
        shown = true
        ui.waitForIdle()
        ui.onNode(hasText("تأكيد", substring = true)).performClick()
        assertEquals(listOf(1 to 18.0), confirmed)
    }

    @Test fun aSearchedProductIsAddedAndConfirmedWithItsTotal() {
        openAt(400.dp)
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
