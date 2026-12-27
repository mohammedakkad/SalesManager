package com.trader.core.data.remote

import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.*
import com.trader.salesmanager.ui.settings.backup.BackupPayload
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await

class ProductFirestoreService(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) : ProductRemote {
    private fun merchantRef(merchantId: String) =
    db.collection("merchants").document(merchantId)

    // مسار الوحدات الجديد — subcollection داخل كل منتج
    private fun unitsRef(merchantId: String, productId: String) =
    merchantRef(merchantId)
    .collection("products")
    .document(productId)
    .collection("units")

    // ── رفع ──────────────────────────────────────────────────────

    override suspend fun uploadProduct(merchantId: String, product: Product) {
        if (FreeUse.isFree(merchantId)) return
        val row = merchantRef(merchantId).collection("products").document(product.id)
        answered { row.set(product.toMap()).await() }
    }

    override suspend fun uploadUnit(merchantId: String, unit: ProductUnit) {
        if (FreeUse.isFree(merchantId)) return
        // ✅ الموقع الجديد داخل المنتج
        val row = unitsRef(merchantId, unit.productId).document(unit.id)
        // A transaction fails without a connection. A plain write would wait on the disk and arrive after later sales,
        // with the stock from before them.
        answered { db.runTransaction { it.set(row, unit.toMap()); true }.await() }
    }

    /**
     * The product and the details of its units in one step. The stock belongs to every device of the shop and arrives with
     * the sales and corrections, so [units] bring theirs only where the server does not have the unit. Returns the stock
     * that the server has.
     */
    suspend fun uploadProductWithUnits(merchantId: String, product: Product, units: List<ProductUnit>): Map<String, Double> {
        if (FreeUse.isFree(merchantId)) return units.associate { it.id to it.quantityInStock }
        val row = merchantRef(merchantId).collection("products").document(product.id)
        val rows = units.associateWith { unitsRef(merchantId, product.id).document(it.id) }
        return answered {
            db.runTransaction { transaction ->
                val there = rows.mapValues { (_, document) -> transaction.get(document) }
                there.forEach { (unit, now) ->
                    if (now.exists()) transaction.update(now.reference, unit.toMap() - "quantityInStock") else transaction.set(now.reference, unit.toMap())
                }
                transaction.set(row, product.toMap())
                there.entries.associate { (unit, now) -> unit.id to (now.getDouble("quantityInStock") ?: unit.quantityInStock) }
            }.await()
        }
    }

    /** The other devices watch the products, not each of their units. */
    suspend fun deleteUnits(merchantId: String, productId: String, unitIds: Collection<String>) {
        if (FreeUse.isFree(merchantId)) return
        db.batch().apply {
            unitIds.forEach { delete(unitsRef(merchantId, productId).document(it)) }
            update(merchantRef(merchantId).collection("products").document(productId), "updatedAt", FieldValue.increment(1))
        }.commit().await()
    }

    override suspend fun deleteProduct(merchantId: String, productId: String) {
        if (FreeUse.isFree(merchantId)) return
        // احذف الوحدات أولاً ثم المنتج
        val units = unitsRef(merchantId, productId).get().await()
        if (units.documents.isNotEmpty()) {
            val batch = db.batch()
            units.documents.forEach {
                batch.delete(it.reference)
            }
            batch.commit().await()
        }
        merchantRef(merchantId).collection("products").document(productId).delete().await()
    }

    override suspend fun deleteUnit(merchantId: String, unitId: String, productId: String) {
        if (FreeUse.isFree(merchantId)) return
        unitsRef(merchantId, productId).document(unitId).delete().await()
    }

    override suspend fun uploadMovement(merchantId: String, movement: StockMovement) {
        if (FreeUse.isFree(merchantId)) return
        merchantRef(merchantId).collection("stock_movements").document(movement.id)
        .set(movement.toMap()).await()
    }

    override suspend fun uploadInvoiceItems(merchantId: String, items: List<InvoiceItem>) {
        if (FreeUse.isFree(merchantId)) return
        if (items.isEmpty()) return
        val batch = db.batch()
        items.forEach {
            item ->
            batch.set(
                merchantRef(merchantId).collection("invoice_items").document(item.id),
                item.toMap()
            )
        }
        batch.commit().await()
    }

    /** Throws when the server does not answer; what this device remembers is no answer. */
    suspend fun isEmptyCatalog(merchantId: String): Boolean = listOf("products", "stock_movements", "invoice_items").all {
        merchantRef(merchantId).collection(it).limit(1).get(Source.SERVER).await().isEmpty
    }

    /** Safe to repeat: every row keeps its id. */
    suspend fun uploadCatalog(merchantId: String, payload: BackupPayload) {
        val merchant = merchantRef(merchantId)
        val rows = payload.products.map { merchant.collection("products").document(it.id) to it.toDomain().toMap() } +
            payload.productUnits.map { unitsRef(merchantId, it.productId).document(it.id) to it.toDomain().toMap() } +
            payload.stockMovements.map { merchant.collection("stock_movements").document(it.id) to it.toDomain().toMap() } +
            payload.invoiceItems.map { merchant.collection("invoice_items").document(it.id) to it.toDomain().toMap() }
        rows.chunked(MAX_BATCH).forEach { part ->
            db.batch().apply { part.forEach { (document, row) -> set(document, row) } }.commit().await()
        }
    }

    // ── سحب كامل عند إعادة التثبيت / التفعيل ────────────────────

    override suspend fun fetchAllProducts(merchantId: String): List<Product> {
        if (FreeUse.isFree(merchantId)) return emptyList()
        return run {
            merchantRef(merchantId).collection("products")
            .get().await()
            .documents.mapNotNull {
                doc ->
                runCatching {
                    val d = doc.data ?: return@mapNotNull null
                    Product(
                        id = doc.id,
                        barcode = d["barcode"] as? String,
                        name = d["name"] as? String ?: return@mapNotNull null,
                        category = d["category"] as? String ?: "",
                        imageUri = d["imageUri"] as? String,
                        merchantId = d["merchantId"] as? String ?: merchantId,
                        createdAt = (d["createdAt"] as? Long) ?: 0L,
                        updatedAt = (d["updatedAt"] as? Long) ?: 0L,
                        syncStatus = SyncStatus.SYNCED
                    )
                }.getOrNull()
            }
        }
    }

    // ✅ جلب وحدات منتج معين من subcollection
    override suspend fun fetchUnitsForProduct(merchantId: String, productId: String): List<ProductUnit> {
        if (FreeUse.isFree(merchantId)) return emptyList()
        return units(unitsRef(merchantId, productId).get().await())
    }

    /** Never from the disk: the stock there is from the last time that somebody asked. */
    suspend fun fetchCurrentUnits(merchantId: String, productId: String): List<ProductUnit> {
        if (FreeUse.isFree(merchantId)) return emptyList()
        return units(answered { unitsRef(merchantId, productId).get(Source.SERVER).await() })
    }

    private fun units(rows: QuerySnapshot): List<ProductUnit> {
        // Reject a malformed monetary/stock snapshot as a whole. Dropping only one
        // unit could make reconciliation interpret that missing row as a deletion.
        return rows.documents.mapNotNull { doc ->
            val d = doc.data ?: return@mapNotNull null
            val parent = d["productId"] as? String ?: return@mapNotNull null
            fun number(field: String): Double {
                val raw = d[field]
                val value = if (raw == null) 0.0 else (raw as? Number)?.toDouble()
                    ?: throw IllegalArgumentException("Catalog unit numeric field is invalid: $field")
                require(value.isFinite()) { "Catalog unit numeric field is nonfinite: $field" }
                return value
            }
            ProductUnit(
                id = doc.id,
                productId = parent,
                unitType = runCatching { UnitType.valueOf(d["unitType"] as? String ?: "") }.getOrDefault(UnitType.PIECE),
                unitLabel = d["unitLabel"] as? String ?: "",
                price = number("price"),
                costPrice = number("costPrice"),
                quantityInStock = number("quantityInStock"),
                itemsPerCarton = (d["itemsPerCarton"] as? Long)?.toInt(),
                lowStockThreshold = number("lowStockThreshold"),
                isDefault = d["isDefault"] as? Boolean ?: false,
                weightUnit = runCatching { WeightUnit.valueOf(d["weightUnit"] as? String ?: "") }.getOrDefault(WeightUnit.KG),
                createdAt = (d["createdAt"] as? Long) ?: 0L,
                updatedAt = (d["updatedAt"] as? Long) ?: 0L,
                syncStatus = SyncStatus.SYNCED
            )
        }
    }

    // ── مراقبة real-time ──────────────────────────────────────────

    override fun observeProducts(merchantId: String): Flow<List<Product>> = listenTo(merchantId) {
        val listener = merchantRef(merchantId).collection("products")
        .addSnapshotListener {
            snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            val list = snapshot.documents.mapNotNull {
                doc ->
                runCatching {
                    val d = doc.data ?: return@mapNotNull null
                    Product(
                        id = doc.id,
                        barcode = d["barcode"] as? String,
                        name = d["name"] as? String ?: return@mapNotNull null,
                        category = d["category"] as? String ?: "",
                        imageUri = d["imageUri"] as? String,
                        merchantId = d["merchantId"] as? String ?: merchantId,
                        createdAt = (d["createdAt"] as? Long) ?: 0L,
                        updatedAt = (d["updatedAt"] as? Long) ?: 0L,
                        syncStatus = SyncStatus.SYNCED
                    )
                }.getOrNull()
            }
            trySend(list)
        }
        awaitClose {
            listener.remove()
        }
    }

    // ── كميات المخزون ─────────────────────────────────────────────
    // ✅ المسار الصحيح: units داخل subcollection المنتج
    // يحتاج productId لأن الوحدات مخزنة في products/{productId}/units/{unitId}

    override suspend fun getRemoteQuantity(merchantId: String, unitId: String, productId: String): Double? =
        if (FreeUse.isFree(merchantId)) null else
        unitsRef(merchantId, productId).document(unitId)
            .get().await().getDouble("quantityInStock")

    override suspend fun updateRemoteQuantity(merchantId: String, unitId: String, qty: Double, productId: String) {
        if (FreeUse.isFree(merchantId)) return
        unitsRef(merchantId, productId).document(unitId)
            .update("quantityInStock", qty, "updatedAt", System.currentTimeMillis()).await()
    }

    // ── toMap ─────────────────────────────────────────────────────

    private fun Product.toMap() = mapOf(
        "id" to id, "barcode" to barcode, "name" to name, "category" to category,
        "imageUri" to imageUri, "merchantId" to merchantId,
        "createdAt" to createdAt, "updatedAt" to updatedAt,
        "syncStatus" to SyncStatus.SYNCED.name
    )

    private fun ProductUnit.toMap() = mapOf(
        "id" to id, "productId" to productId, "unitType" to unitType.name,
        "unitLabel" to unitLabel, "price" to price, "costPrice" to costPrice,
        "quantityInStock" to quantityInStock, "itemsPerCarton" to itemsPerCarton,
        "lowStockThreshold" to lowStockThreshold, "isDefault" to isDefault,
        "weightUnit" to weightUnit.name, "createdAt" to createdAt,
        "updatedAt" to updatedAt, "syncStatus" to SyncStatus.SYNCED.name
    )

    private fun StockMovement.toMap() = mapOf(
        "id" to id, "productId" to productId, "productName" to productName,
        "unitId" to unitId, "unitLabel" to unitLabel,
        "movementType" to movementType.name, "quantity" to quantity,
        "quantityBefore" to quantityBefore, "quantityAfter" to quantityAfter,
        "relatedTransactionId" to relatedTransactionId, "note" to note,
        "merchantId" to merchantId, "createdAt" to createdAt
    )

    private fun InvoiceItem.toMap() = mapOf(
        "id" to id, "transactionId" to transactionId,
        "productId" to productId, "productName" to productName,
        "unitId" to unitId, "unitLabel" to unitLabel,
        "quantity" to quantity, "pricePerUnit" to pricePerUnit,
        "totalPrice" to totalPrice, "merchantId" to merchantId
    )

    private companion object {
        const val MAX_BATCH = 400
    }
}
