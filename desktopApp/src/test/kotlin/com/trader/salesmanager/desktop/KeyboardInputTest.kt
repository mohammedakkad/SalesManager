package com.trader.salesmanager.desktop

import com.trader.salesmanager.ui.input.ComputerInput
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.Shortcut
import com.trader.salesmanager.desktop.screens.ScreenTest
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsContent
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsViewModel
import androidx.compose.runtime.CompositionLocalProvider
import com.trader.core.domain.repository.ProductRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.Test

class KeyboardInputTest : ScreenTest() {
    private val input = ComputerInput()
    private val passed = java.util.concurrent.CopyOnWriteArrayList<Char>()
    private val keyboard = KeyboardInput(input) { _, event -> if (event.id == KeyEvent.KEY_TYPED) passed += event.keyChar }
    private val field = JPanel()

    private fun key(id: Int, code: Int, char: Char, modifiers: Int = 0) =
        keyboard.dispatchKeyEvent(KeyEvent(field, id, 0, modifiers, code, char))

    private fun type(text: String) = text.forEach {
        val code = if (it == '\n') KeyEvent.VK_ENTER else it.code
        key(KeyEvent.KEY_PRESSED, code, it)
        key(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, it)
        key(KeyEvent.KEY_RELEASED, code, it)
    }

    private fun invoicePage(): ProductRepository {
        val products = mockk<ProductRepository>(relaxed = true) {
            every { getAllProducts() } returns flowOf(emptyList())
            coEvery { getProductByBarcode(any()) } returns null
        }
        open {
            CompositionLocalProvider(LocalComputerInput provides input) {
                InvoiceItemsContent("أحمد", {}, null, { _, _ -> }, InvoiceItemsViewModel(products), null)
            }
        }
        ui.waitForIdle()
        return products
    }

    @Test fun aScannedCodeGoesToThePageAndNotIntoTheFocusedField() {
        val products = invoicePage()
        assertTrue(input.wantsScans)
        SwingUtilities.invokeAndWait { type("6291041500213\n") }
        ui.waitForIdle()
        coVerify(timeout = 5_000, exactly = 1) { products.getProductByBarcode("6291041500213") }
        assertTrue(passed.isEmpty(), passed.toString())
    }

    @Test fun typingByHandReachesTheFieldInOrder() {
        invoicePage()
        SwingUtilities.invokeAndWait { type("12") }
        ui.waitUntil(5_000) { passed.size == 2 }
        // Three quick characters and Enter are no barcode.
        SwingUtilities.invokeAndWait { type("345"); assertFalse(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER, '\n')) }
        assertEquals("12345", passed.joinToString(""))
    }

    @Test fun nothingIsHeldWhereNoCodeIsWanted() = SwingUtilities.invokeAndWait {
        assertFalse(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_1, '1'))
        assertFalse(key(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, '1'))
    }

    @Test fun controlWithAKeyIsAShortcut() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val pressed = mutableListOf<Shortcut>()
        scope.launch { input.shortcuts.collect { pressed += it } }
        assertTrue(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_N, 'n', InputEvent.CTRL_DOWN_MASK))
        assertFalse(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_C, 'c', InputEvent.CTRL_DOWN_MASK))
        assertFalse(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_N, 'n'))
        assertEquals(listOf(Shortcut.NEW_SALE), pressed)
        scope.cancel()
    }
}
