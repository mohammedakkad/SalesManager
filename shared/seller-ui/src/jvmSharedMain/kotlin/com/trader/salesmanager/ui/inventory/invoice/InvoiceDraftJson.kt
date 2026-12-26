package com.trader.salesmanager.ui.inventory.invoice

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** One line of the invoice draft that the sale form and the item editor pass to each other as JSON. */
internal data class InvoiceDraftLine(
    val productId: String,
    val unitId: String,
    val price: Double,
    val displayQty: Double,
    val displayWeightUnit: SaleWeightUnit,
)

/** Fails when [json] is not a complete draft. A missing or unknown weight unit means kilograms. */
internal fun parseInvoiceDraft(json: String): List<InvoiceDraftLine> = JsonParser.parseString(json).asJsonArray.map {
    val line = it.asJsonObject
    fun required(key: String) = requireNotNull(line.get(key)) { "Draft line without $key" }
    InvoiceDraftLine(
        productId = required("productId").asString,
        unitId = required("unitId").asString,
        price = required("price").asDouble,
        displayQty = required("displayQty").asDouble,
        displayWeightUnit = runCatching { SaleWeightUnit.valueOf(required("displayWeightUnit").asString) }
            .getOrDefault(SaleWeightUnit.KG),
    )
}

/** The names are for reading only: the lines are rebuilt from the ids. */
fun invoiceDraftJson(lines: List<InvoiceLineItem>): String = JsonArray().apply {
    lines.forEach { line ->
        require(line.displayQty.isFinite() && line.effectivePrice.isFinite())
        add(JsonObject().apply {
            addProperty("productId", line.product.product.id)
            addProperty("productName", line.product.product.name)
            addProperty("unitId", line.selectedUnit.id)
            addProperty("unitLabel", line.selectedUnit.unitLabel)
            addProperty("displayQty", line.displayQty)
            addProperty("displayWeightUnit", line.displayWeightUnit.name)
            addProperty("price", line.effectivePrice)
        })
    }
}.toString()
