package com.trader.salesmanager.desktop.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.ProductWithUnits
import com.trader.core.util.ConnectivityStatus
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.StockRepository
import com.trader.salesmanager.ui.inventory.addedit.AddEditProductContent
import com.trader.salesmanager.ui.inventory.addedit.AddEditProductViewModel
import com.trader.salesmanager.ui.inventory.detail.ProductDetailScreen
import com.trader.salesmanager.ui.inventory.detail.ProductDetailViewModel
import com.trader.salesmanager.ui.inventory.list.InventoryListContent
import com.trader.salesmanager.ui.inventory.list.InventoryListViewModel
import com.trader.salesmanager.ui.scanner.BarcodeScanner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class ProductScreensTest : ScreenTest() {
    private fun product(id: String, name: String, barcode: String, stock: Double) = ProductWithUnits(
        Product(id = id, name = name, barcode = barcode, category = "مشروبات"),
        listOf(ProductUnit("$id-u", id, unitLabel = "حبة", price = 4.5, quantityInStock = stock, lowStockThreshold = 5.0, isDefault = true))
    )
    private val water = product("water", "ماء معدني", "6223001234567", 40.0)
    private val juice = product("juice", "عصير برتقال", "6223007654321", 2.0)
    private val products = mockk<ProductRepository>(relaxed = true) {
        every { getAllProducts() } returns MutableStateFlow(listOf(water, juice))
        coEvery { getBarcodeConflict(any(), any()) } returns null
    }
    private val connectivity = mockk<ConnectivityStatus> { every { isOnlineFlow } returns MutableStateFlow(true) }

    @Test fun aBarcodeTypedByAUsbScannerFindsTheProduct() {
        val done = mutableListOf<Any>()
        val viewModel = InventoryListViewModel(products, connectivity)
        open {
            InventoryListContent({}, { done += it }, {}, {}, viewModel = viewModel, isExporting = false,
                onExport = { rows -> done.add(rows.map { it.product.id }) }, barcodeScanner = null)
        }
        ui.onAllNodesWithContentDescription("مسح الباركود").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        assertRightOf(ui.onNodeWithText("المخزن"), ui.onNodeWithContentDescription("تصدير Excel"))
        picture("products")
        ui.onNodeWithContentDescription("تصدير Excel").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("6223007654321")
        ui.waitForIdle()
        ui.onNodeWithText("ماء معدني").assertDoesNotExist()
        ui.onNodeWithText("عصير برتقال").performClick()
        assertEquals(listOf<Any>(listOf("water", "juice"), "juice"), done)
    }

    @Test fun aCameraFromThePlatformFillsTheSearch() {
        coEvery { products.getProductByBarcode("6223001234567") } returns water
        val camera: BarcodeScanner = { onBarcodeDetected, _ ->
            LaunchedEffect(Unit) { onBarcodeDetected("6223001234567") }
        }
        var opened = ""
        val viewModel = InventoryListViewModel(products, connectivity)
        open {
            InventoryListContent({}, { opened = it }, {}, {}, viewModel = viewModel, isExporting = false, onExport = {},
                barcodeScanner = camera)
        }
        ui.onNodeWithContentDescription("مسح الباركود").performClick()
        ui.waitForIdle()
        assertEquals("water", opened)
        ui.onNodeWithText("المخزن").assertExists()
    }

    @Test fun aNewProductIsSavedWithItsPriceAndStock() {
        val viewModel = AddEditProductViewModel(products)
        var left = 0
        open { AddEditProductContent(null, "6223009999999", { left++ }, viewModel, barcodeScanner = null) }
        passTime(1_000)
        ui.onNode(hasSetTextAction() and hasText("6223009999999")).assertExists()
        ui.onNode(hasSetTextAction() and hasText("اسم الصنف *")).performTextInput("شاي")
        ui.onNode(hasSetTextAction() and hasText("سعر البيع ₪")).performScrollTo().performTextInput("7.25")
        picture("product-add")
        assertEquals(true, viewModel.uiState.value.isValid)
        ui.runOnIdle { viewModel.save() }
        passTime(1_000)
        ui.waitUntil(5_000) { left == 1 }
        coVerify(exactly = 1) {
            products.saveProduct(match { it.name == "شاي" && it.barcode == "6223009999999" }, match { it.single().price == 7.25 }, any())
        }
    }

    /** The page is built again when a phone is turned, and then asks for the product once more. */
    @Test fun turningThePhoneKeepsWhatWasTypedForAProduct() {
        coEvery { products.getProductById("water") } returns water
        val existing = AddEditProductViewModel(products)
        val scanned = AddEditProductViewModel(products)
        var shown by mutableStateOf(true)
        var id by mutableStateOf<String?>("water")
        open { if (shown) AddEditProductContent(id, "6223001111111".takeIf { id == null }, {}, if (id == null) scanned else existing, barcodeScanner = null) }
        ui.runOnIdle { existing.setName("ماء كبير"); existing.updateUnitPrice(0, "5") }
        shown = false
        ui.waitForIdle()
        shown = true
        ui.waitForIdle()
        assertEquals("ماء كبير" to "5", existing.uiState.value.let { it.name to it.units.single().price })
        id = null
        ui.waitForIdle()
        ui.runOnIdle { scanned.setBarcode("6223002222222") }
        shown = false
        ui.waitForIdle()
        shown = true
        ui.waitForIdle()
        assertEquals("6223002222222", scanned.uiState.value.barcode)
    }

    @Test fun theStockOfTheDefaultUnitIsOpenWhereThereIsRoom() {
        val stock = mockk<StockRepository>(relaxed = true) { every { getMovementsForProduct(any(), any()) } returns MutableStateFlow(emptyList()) }
        val carton = water.units.single().copy(id = "water-c", unitLabel = "كرتون", quantityInStock = 6.0, isDefault = false)
        val both = MutableStateFlow(listOf(water.copy(units = water.units + carton)))
        val shop = mockk<ProductRepository>(relaxed = true) { every { getAllProducts() } returns both }
        open { ProductDetailScreen("water", {}, {}, ProductDetailViewModel(shop, stock, "water")) }
        ui.onNodeWithText("مخزون حبة").assertExists()
        ui.onNodeWithText("6 كرتون").performClick()
        ui.onNodeWithText("مخزون كرتون").assertExists()
        ui.onNodeWithText("إضافة").performClick()
        ui.onNodeWithText("إضافة من كرتون").assertExists()
    }

    @Test fun thePageTakesStockOutAndAsksBeforeDeleting() {
        val stock = mockk<StockRepository>(relaxed = true) {
            every { getMovementsForProduct(any(), any()) } returns MutableStateFlow(emptyList())
        }
        val viewModel = ProductDetailViewModel(products, stock, "water")
        open { ProductDetailScreen("water", {}, {}, viewModel) }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithContentDescription("تعديل الصنف"))
        picture("product-details")
        ui.onNodeWithContentDescription("حذف الصنف").performClick()
        coVerify(exactly = 0) { products.deleteProduct(any()) }
        ui.onNodeWithText("إلغاء").performClick()
        ui.onNodeWithText("40 حبة").performClick()
        ui.onNodeWithText("خصم").performScrollTo().performClick()
        ui.onNode(hasSetTextAction() and hasText("الكمية")).performTextInput("3")
        ui.onNodeWithText("تطبيق").performClick()
        coVerify(exactly = 1, timeout = 5_000) {
            stock.manualAdjust("water", "water-u", -3.0, any(), "ماء معدني", "حبة", "")
        }
    }
}
