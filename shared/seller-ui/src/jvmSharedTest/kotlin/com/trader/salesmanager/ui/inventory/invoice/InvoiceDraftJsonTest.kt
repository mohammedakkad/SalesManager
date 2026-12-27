package com.trader.salesmanager.ui.inventory.invoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class InvoiceDraftJsonTest {
    /** Written by org.json, which earlier versions used and a restored back stack can still hold: whole numbers have no fraction, slashes are escaped. */
    @Test fun readsADraftWrittenByOrgJson() = assertEquals(
        listOf(InvoiceDraftLine("p/1", "كيلو", 20.0, 2.5, SaleWeightUnit.GRAM)),
        parseInvoiceDraft("""[{"productId":"p\/1","unitId":"كيلو","displayQty":2.5,"displayWeightUnit":"GRAM","price":20}]"""),
    )

    @Test fun aMissingOrUnknownWeightUnitMeansKilograms() {
        val line = """{"productId":"p","unitId":"u","displayQty":1,"price":1%s}"""
        listOf("", ""","displayWeightUnit":"STONE"""", ""","displayWeightUnit":null""").forEach {
            assertEquals(SaleWeightUnit.KG, parseInvoiceDraft("[" + line.format(it) + "]").single().displayWeightUnit)
        }
    }

    @Test fun anIncompleteDraftIsRejectedAsAWhole() {
        listOf("broken", "", "{}", "[{}]", """[{"productId":"p","unitId":"u","displayQty":1}]""", """[{"productId":"p"""").forEach {
            assertThrows(it, Exception::class.java) { parseInvoiceDraft(it) }
        }
    }
}
