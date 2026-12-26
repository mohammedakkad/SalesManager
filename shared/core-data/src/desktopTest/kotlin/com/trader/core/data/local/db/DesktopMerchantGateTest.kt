package com.trader.core.data.local.db

import com.trader.core.domain.free.FreeUse
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopMerchantGateTest {
    private val root = kotlin.io.path.createTempDirectory("desktop-gate").toFile()
    private var restarts = 0
    private fun start() = DesktopMerchantGate(root) { restarts++ }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    @Test fun theFirstMerchantKeepsTheFirstDatabaseWithoutARestart() {
        val gate = start()
        assertEquals(DESKTOP_DB_FILE, gate.databaseFile.name)
        assertFalse(gate.select("A1"))
        assertTrue(gate.isOpenFor("A1"))
        assertEquals(DESKTOP_DB_FILE, start().databaseFile.name)
    }

    @Test fun anotherMerchantGetsAnotherFileAfterARestartAndContinuesOnce() {
        val first = start().apply { select("A1") }
        assertTrue(first.select("B2"))
        assertFalse(first.isOpenFor("B2"))
        first.restartToContinue("B2")
        assertEquals(1, restarts)

        val second = start()
        assertEquals(File(root, "sales_manager_B2.db"), second.databaseFile)
        assertTrue(second.isOpenFor("B2"))
        assertFalse(second.isOpenFor("A1"))
        assertEquals("B2", second.takePendingCode())
        assertNull(second.takePendingCode())
        assertNull(start().takePendingCode())

        assertTrue(second.select("A1"))
        assertEquals(DESKTOP_DB_FILE, start().databaseFile.name)
    }

    @Test fun freeUseTakesANewDatabaseAtOnceAndAnAccountThenGetsItsOwn() {
        val gate = start()
        assertFalse(gate.select(FreeUse.MERCHANT))
        assertTrue(gate.isOpenFor(FreeUse.MERCHANT))
        assertTrue(gate.select("A1"))
        assertEquals("sales_manager_A1.db", start().databaseFile.name)
        assertTrue(start().select(FreeUse.MERCHANT))
        assertEquals(DESKTOP_DB_FILE, start().databaseFile.name)
    }

    @Test fun freeUseLeavesRowsAloneThatNobodyIsKnownToOwn() {
        File(root, DESKTOP_DB_FILE).writeText("rows of someone who signed out")
        assertTrue(start().select(FreeUse.MERCHANT))
        val free = start()
        assertEquals("sales_manager_${FreeUse.MERCHANT}.db", free.databaseFile.name)
        assertTrue(free.isOpenFor(FreeUse.MERCHANT))
        assertTrue(free.select("A1"))
        assertEquals(DESKTOP_DB_FILE, start().databaseFile.name) // as if free use had never been
    }
}
