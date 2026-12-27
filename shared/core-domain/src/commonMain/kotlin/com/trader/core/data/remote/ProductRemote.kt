package com.trader.core.data.remote

import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.StockMovement
import kotlinx.coroutines.flow.Flow

/** Product catalog, stock movements and invoice items. Every call is scoped to one [merchantId]. */
interface ProductRemote {
    suspend fun uploadProduct(merchantId: String, product: Product)
    suspend fun uploadUnit(merchantId: String, unit: ProductUnit)
    suspend fun deleteProduct(merchantId: String, productId: String)
    suspend fun deleteUnit(merchantId: String, unitId: String, productId: String)
    suspend fun uploadMovement(merchantId: String, movement: StockMovement)
    suspend fun uploadInvoiceItems(merchantId: String, items: List<InvoiceItem>)
    suspend fun fetchAllProducts(merchantId: String): List<Product>
    suspend fun fetchUnitsForProduct(merchantId: String, productId: String): List<ProductUnit>
    fun observeProducts(merchantId: String): Flow<List<Product>>
    suspend fun getRemoteQuantity(merchantId: String, unitId: String, productId: String): Double?
    suspend fun updateRemoteQuantity(merchantId: String, unitId: String, qty: Double, productId: String)
}
