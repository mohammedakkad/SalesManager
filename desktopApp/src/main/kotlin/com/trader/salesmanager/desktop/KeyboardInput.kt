package com.trader.salesmanager.desktop

import com.trader.salesmanager.ui.input.ComputerInput
import com.trader.salesmanager.ui.input.Shortcut
import java.awt.Component
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.event.KeyEvent
import javax.swing.Timer

/**
 * Sees every key before the window does. Ctrl with a key is a [Shortcut].
 *
 * A USB barcode scanner is a keyboard that types very fast and ends with Enter. While a page wants barcodes, a typed
 * character waits [HOLD_MILLIS] for the next one: a scanner's code goes to the page as a whole and never into the field
 * that has the focus (it could be a price), while a person's typing continues after that unnoticeable wait.
 */
class KeyboardInput(
    private val input: ComputerInput,
    private val passOn: (Component, KeyEvent) -> Unit = KeyboardFocusManager.getCurrentKeyboardFocusManager()::redispatchEvent
) : KeyEventDispatcher {
    private val held = mutableListOf<KeyEvent>()
    private val typed = StringBuilder()
    private val giveUp = Timer(HOLD_MILLIS) { release() }.apply { isRepeats = false }
    private var swallowEnter = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = shortcut(event) || scanner(event)

    private fun shortcut(event: KeyEvent): Boolean {
        if (event.id != KeyEvent.KEY_PRESSED || !event.isControlDown || event.isAltDown || event.isShiftDown) return false
        input.press(SHORTCUTS[event.keyCode] ?: return false)
        return true
    }

    private fun scanner(event: KeyEvent): Boolean {
        val enter = event.keyCode == KeyEvent.VK_ENTER || (event.id == KeyEvent.KEY_TYPED && event.keyChar in "\r\n")
        if (swallowEnter && enter) { // the rest of the Enter that ended a code
            if (event.id == KeyEvent.KEY_RELEASED) swallowEnter = false
            return true
        }
        swallowEnter = false
        val printable = event.keyChar != KeyEvent.CHAR_UNDEFINED && !event.keyChar.isISOControl()
        val modified = event.isControlDown || event.isAltDown || event.isMetaDown
        if (!input.wantsScans || modified) return pass()
        if (enter) {
            if (event.id != KeyEvent.KEY_PRESSED || typed.length < MIN_LENGTH) return pass()
            val code = typed.toString()
            forget()
            swallowEnter = true
            input.scanned(code)
            return true
        }
        if (!printable && held.isEmpty()) return false
        if (!printable && event.keyCode != KeyEvent.VK_SHIFT) return pass()
        if (event.id == KeyEvent.KEY_RELEASED && held.isEmpty()) return false
        held += event
        if (event.id == KeyEvent.KEY_TYPED) typed.append(event.keyChar)
        if (event.id != KeyEvent.KEY_RELEASED) giveUp.restart()
        return true
    }

    /** What waited goes first, so that the order of the keys stays. */
    private fun pass(): Boolean {
        release()
        return false
    }

    private fun release() {
        val events = held.toList()
        forget()
        events.forEach { passOn(it.component, it) }
    }

    private fun forget() {
        giveUp.stop()
        held.clear()
        typed.clear()
    }

    private companion object {
        /** Scanners send a character every 1 to 20 ms, fast typists every 60 ms or more. */
        const val HOLD_MILLIS = 35
        const val MIN_LENGTH = 4
        val SHORTCUTS = mapOf(
            KeyEvent.VK_N to Shortcut.NEW_SALE, KeyEvent.VK_L to Shortcut.SALES, KeyEvent.VK_COMMA to Shortcut.SETTINGS,
            KeyEvent.VK_1 to Shortcut.HOME, KeyEvent.VK_2 to Shortcut.CUSTOMERS, KeyEvent.VK_3 to Shortcut.STOCK,
            KeyEvent.VK_4 to Shortcut.DEBTS, KeyEvent.VK_5 to Shortcut.REPORTS
        )
    }
}
